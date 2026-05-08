"""A1 Source Code Analyzer — Tree-sitter implementation.

Replaces the MockLlmProvider fixture for real-LLM mode with an actual
walk over the uploaded source archive. Output schema must stay
identical to ``mocks/fixtures/a1_code_map_default.json`` so downstream
A2/A3 prompts don't need to change.

Scope:
  * P2-S2: Java — class/method extraction, Spring HTTP endpoint
    detection, dependency graph from @Autowired fields, naive domain
    classification.
  * P2-S3: TypeScript / TSX additive — populates ``components`` array
    with exported React components (function/class with uppercase
    first letter) and adds plain TS classes to ``modules.classes``.
    No FE-side endpoint detection yet — that needs heuristic
    recognition of axios/fetch call sites and is deferred to P2-S4.

Out of scope (still deferred):
  * Class-graph beyond direct @Autowired (constructor injection,
    field initializers, @Bean factories).
  * Coverage / complexity metrics.
  * Cross-language dependency graph (e.g. TSX component calling a
    Spring endpoint).
"""

from __future__ import annotations

import io
import os
import re
import zipfile
from dataclasses import dataclass, field
from typing import Any

import structlog

log = structlog.get_logger()

# Class-level Spring stereotypes that should appear in the dependency
# classification output. Method-level mapping annotations are detected
# separately for endpoints.
_STEREOTYPE_ANNOTATIONS = {
    "RestController": "ui",
    "Controller": "ui",
    "Service": "business",
    "Repository": "business",
    "Component": "business",
    "Configuration": "business",
}

# HTTP-mapping annotations and their default verb. RequestMapping is
# special — its verb comes from a method= argument.
_HTTP_VERB_BY_ANNOTATION = {
    "GetMapping": "GET",
    "PostMapping": "POST",
    "PutMapping": "PUT",
    "DeleteMapping": "DELETE",
    "PatchMapping": "PATCH",
    "RequestMapping": None,  # parsed from arg
}

# Naive domain heuristics for the domainClassification block. Real
# implementation in P2-S3+ will use embedding similarity.
_DOMAIN_KEYWORDS = {
    "auth":    ["auth", "login", "jwt", "session", "credential", "password"],
    "payment": ["payment", "billing", "invoice", "subscription", "checkout"],
    "session": ["session", "token", "cookie"],
    "ui":      ["controller", "view", "rest", "page"],
}


@dataclass
class _ParsedClass:
    name: str
    module: str
    module_path: str
    annotations: list[str] = field(default_factory=list)
    methods: list[dict[str, Any]] = field(default_factory=list)
    dependencies: list[str] = field(default_factory=list)  # @Autowired field types


class TreeSitterA1:
    """Walks a ZIP byte buffer, parses every .java file, emits a CodeMap dict."""

    def __init__(self) -> None:
        # Lazy grammar load so apps in mock mode never pay the import cost.
        try:
            from tree_sitter_languages import get_parser
        except ImportError as e:
            raise RuntimeError(
                "tree_sitter_languages not installed — required for real A1 mode. "
                "Install with `uv pip install -e .[dev]`."
            ) from e
        self._java_parser = get_parser("java")
        # TS/TSX parsers loaded but tolerated as None if the grammar pack
        # ever ships without them — Java-only repos still work.
        try:
            self._ts_parser = get_parser("typescript")
        except Exception as e:  # pragma: no cover
            log.warning("a1.ts_parser_unavailable", error=str(e))
            self._ts_parser = None
        try:
            self._tsx_parser = get_parser("tsx")
        except Exception as e:  # pragma: no cover
            log.warning("a1.tsx_parser_unavailable", error=str(e))
            self._tsx_parser = None

    # Backwards-compat alias used by older code paths that referenced the
    # single-parser field. Routes to the Java grammar.
    @property
    def _parser(self) -> Any:
        return self._java_parser

    # -----------------------------------------------------------------
    # Entry point
    # -----------------------------------------------------------------

    def analyze_zip(
        self,
        zip_bytes: bytes,
        source_root_path: str,
        target_module: str | None = None,
    ) -> dict:
        """Parse the archive and return a CodeMap matching the v0 fixture shape.

        ``source_root_path`` filters which entries we consider — typically
        ``src/main/java``. Entries outside the prefix are skipped without
        a warning so a multi-module gradle repo doesn't spam the log.
        """
        modules: dict[str, dict[str, Any]] = {}
        endpoints: list[dict[str, Any]] = []
        edges: list[dict[str, str]] = []
        components: list[dict[str, Any]] = []
        classes_by_name: dict[str, _ParsedClass] = {}
        scanned = 0
        partial = False

        with zipfile.ZipFile(io.BytesIO(zip_bytes)) as zf:
            for name in zf.namelist():
                ext = self._extension_kind(name)
                if ext is None:
                    continue
                if source_root_path and source_root_path not in name:
                    continue
                if target_module and target_module not in name:
                    continue

                try:
                    raw = zf.read(name)
                except (KeyError, zipfile.BadZipFile) as e:
                    log.warning("a1.zip_read_failed", file=name, error=str(e))
                    partial = True
                    continue

                module_name = self._module_from_path(name, source_root_path)
                module_path = os.path.dirname(name)
                module = modules.setdefault(
                    module_name,
                    {
                        "name": module_name,
                        "description": "",
                        "path": module_path,
                        "domain": "business",
                        "classes": [],
                    },
                )

                try:
                    if ext == "java":
                        parsed = self._parse_java_file(raw, module_name, module_path)
                        for pc in parsed:
                            classes_by_name[pc.name] = pc
                            if pc.name not in module["classes"]:
                                module["classes"].append(pc.name)
                            self._collect_endpoints_from_class(pc, module_name, endpoints)
                            for dep_class in pc.dependencies:
                                edges.append({
                                    "from": pc.name,
                                    "to": dep_class,
                                    "kind": "autowired",
                                })
                    elif ext in ("ts", "tsx"):
                        ts_classes, ts_components = self._parse_typescript_file(
                            raw, module_name, module_path, name, is_tsx=(ext == "tsx")
                        )
                        for pc in ts_classes:
                            classes_by_name[pc.name] = pc
                            if pc.name not in module["classes"]:
                                module["classes"].append(pc.name)
                        components.extend(ts_components)
                except Exception as e:
                    log.warning("a1.parse_failed", file=name, error=str(e))
                    partial = True
                    continue
                scanned += 1

        return {
            "modules": list(modules.values()),
            "endpoints": endpoints,
            "components": components,
            "dependencyGraph": {"edges": edges},
            "domainClassification": self._classify_domains(classes_by_name),
            "summary": {
                "filesScanned": scanned,
                "endpointsFound": len(endpoints),
                "componentsFound": len(components),
                "specDocAttached": False,
                "partialParse": partial,
            },
        }

    @staticmethod
    def _extension_kind(filename: str) -> str | None:
        lower = filename.lower()
        if lower.endswith(".java"):
            return "java"
        if lower.endswith(".tsx"):
            return "tsx"
        if lower.endswith(".ts") and not lower.endswith(".d.ts"):
            return "ts"
        return None

    # -----------------------------------------------------------------
    # Java AST walk
    # -----------------------------------------------------------------

    def _parse_java_file(
        self,
        source: bytes,
        module_name: str,
        module_path: str,
    ) -> list[_ParsedClass]:
        tree = self._parser.parse(source)
        root = tree.root_node
        out: list[_ParsedClass] = []
        for class_node in self._iter(root, "class_declaration"):
            class_name = self._child_text(class_node, source, "name") or "(anonymous)"
            annotations = self._collect_annotations(class_node, source)
            methods, deps = self._walk_class_body(class_node, source)
            out.append(_ParsedClass(
                name=class_name,
                module=module_name,
                module_path=module_path,
                annotations=annotations,
                methods=methods,
                dependencies=deps,
            ))
        return out

    def _walk_class_body(
        self,
        class_node: Any,
        source: bytes,
    ) -> tuple[list[dict[str, Any]], list[str]]:
        methods: list[dict[str, Any]] = []
        deps: list[str] = []
        body = class_node.child_by_field_name("body")
        if body is None:
            return methods, deps

        for child in body.children:
            if child.type == "method_declaration":
                methods.append(self._parse_method(child, source))
            elif child.type == "field_declaration":
                # @Autowired / @Inject fields — record the field type as a dep.
                anns = self._collect_annotations(child, source)
                if any(a in ("Autowired", "Inject") for a in anns):
                    type_node = child.child_by_field_name("type")
                    if type_node is not None:
                        type_text = self._slice(source, type_node).strip()
                        # Strip generics: List<Foo> -> List
                        bare = re.sub(r"<.*?>", "", type_text).strip()
                        if bare and bare[0].isupper():
                            deps.append(bare)
        return methods, deps

    def _parse_method(self, node: Any, source: bytes) -> dict[str, Any]:
        annotations = self._collect_annotation_calls(node, source)
        name = self._child_text(node, source, "name") or "(unnamed)"
        type_node = node.child_by_field_name("type")
        return_type = self._slice(source, type_node).strip() if type_node else "void"
        params_node = node.child_by_field_name("parameters")
        params = self._parse_parameters(params_node, source) if params_node else []

        # Endpoint info — stored verbatim, resolved against class-level
        # @RequestMapping prefix during _collect_endpoints_from_class.
        endpoint_info = None
        for ann_name, args in annotations:
            verb = _HTTP_VERB_BY_ANNOTATION.get(ann_name)
            if verb is not None or ann_name == "RequestMapping":
                path = _extract_string_arg(args)
                if ann_name == "RequestMapping":
                    verb = _extract_method_arg(args) or "GET"
                endpoint_info = {"verb": verb, "path": path or ""}
                break

        return {
            "name": name,
            "returnType": return_type,
            "parameters": params,
            "annotations": [a for a, _ in annotations],
            "endpoint": endpoint_info,
        }

    def _parse_parameters(self, params_node: Any, source: bytes) -> list[dict[str, Any]]:
        out: list[dict[str, Any]] = []
        for p in params_node.children:
            if p.type != "formal_parameter":
                continue
            type_node = p.child_by_field_name("type")
            name_node = p.child_by_field_name("name")
            type_text = self._slice(source, type_node).strip() if type_node else ""
            name_text = self._slice(source, name_node).strip() if name_node else ""
            anns = self._collect_annotations(p, source)
            origin = "body"
            if "PathVariable" in anns:
                origin = "path"
            elif "RequestParam" in anns:
                origin = "query"
            elif "RequestHeader" in anns:
                origin = "header"
            out.append(
                {
                    "name": name_text,
                    "type": type_text,
                    "in": origin,
                    "required": True,
                }
            )
        return out

    def _collect_endpoints_from_class(
        self,
        pc: _ParsedClass,
        module_name: str,
        endpoints: list[dict[str, Any]],
    ) -> None:
        # Class-level @RequestMapping prefix, if any.
        prefix = ""
        for ann_name, args in self._iter_annotation_calls_from_strings(pc.annotations):
            if ann_name == "RequestMapping":
                prefix = _extract_string_arg(args) or ""
                break
        for m in pc.methods:
            ep = m.get("endpoint")
            if not ep:
                continue
            full_path = (prefix + ep["path"]).replace("//", "/") or "/"
            endpoints.append({
                "httpMethod": ep["verb"],
                "path": full_path,
                "handlerClass": pc.name,
                "handlerMethod": m["name"],
                "parameters": m["parameters"],
                "returnType": m["returnType"],
                "validation": [],
                "module": module_name,
            })

    # -----------------------------------------------------------------
    # Helpers
    # -----------------------------------------------------------------

    def _iter(self, node: Any, type_name: str):
        """Depth-first iteration that yields every descendant of the given type."""
        stack = [node]
        while stack:
            n = stack.pop()
            if n.type == type_name:
                yield n
            stack.extend(n.children)

    def _slice(self, source: bytes, node: Any) -> str:
        return source[node.start_byte:node.end_byte].decode("utf-8", errors="replace")

    def _child_text(self, node: Any, source: bytes, field_name: str) -> str | None:
        c = node.child_by_field_name(field_name)
        return self._slice(source, c) if c else None

    def _collect_annotations(self, node: Any, source: bytes) -> list[str]:
        """Returns annotation NAMES only (e.g. ['Autowired', 'Override'])."""
        names: list[str] = []
        for child in node.children:
            if child.type in ("marker_annotation", "annotation"):
                ident = child.child_by_field_name("name")
                if ident is not None:
                    text = self._slice(source, ident).strip()
                    # Drop fully-qualified prefix: org.springframework.X -> X
                    names.append(text.rsplit(".", 1)[-1])
            elif child.type == "modifiers":
                names.extend(self._collect_annotations(child, source))
        return names

    def _collect_annotation_calls(
        self,
        node: Any,
        source: bytes,
    ) -> list[tuple[str, str]]:
        """Returns [(name, raw_argument_list_text), ...] for each annotation
        — including marker_annotation where the argument list is empty."""
        out: list[tuple[str, str]] = []
        for child in node.children:
            if child.type in ("marker_annotation", "annotation"):
                ident = child.child_by_field_name("name")
                if ident is None:
                    continue
                name = self._slice(source, ident).rsplit(".", 1)[-1]
                args_node = child.child_by_field_name("arguments")
                args_text = self._slice(source, args_node) if args_node else ""
                out.append((name, args_text))
            elif child.type == "modifiers":
                out.extend(self._collect_annotation_calls(child, source))
        return out

    def _iter_annotation_calls_from_strings(
        self,
        annotations: list[str],
    ) -> list[tuple[str, str]]:
        """Bare-name fallback when we only kept names not args. Returns
        [(name, '')] so the caller's logic still works for the marker
        case where there are no args anyway."""
        return [(a, "") for a in annotations]

    # -----------------------------------------------------------------
    # TypeScript / TSX walk (P2-S3.4)
    # -----------------------------------------------------------------

    def _parse_typescript_file(
        self,
        source: bytes,
        module_name: str,
        module_path: str,
        file_path: str,
        is_tsx: bool,
    ) -> tuple[list[_ParsedClass], list[dict[str, Any]]]:
        """Parse a .ts / .tsx file. Returns (classes, components).

        * Classes: every {@code class_declaration} becomes one entry,
          regardless of export status — matches the Java side which
          also includes private/package classes.
        * Components: every exported function or class whose name starts
          with an uppercase letter is treated as a React component. The
          heuristic matches React's own JSX-vs-HTML disambiguation rule
          and is good enough for the demo demos.
        """
        parser = self._tsx_parser if is_tsx else self._ts_parser
        if parser is None:
            return [], []
        tree = parser.parse(source)
        root = tree.root_node

        classes: list[_ParsedClass] = []
        components: list[dict[str, Any]] = []

        # Collect every (name, is_exported, kind) triple from the tree
        # so we don't double-process via separate traversals.
        for node in self._iter(root, "class_declaration"):
            name = self._child_text(node, source, "name") or "(anonymous)"
            classes.append(_ParsedClass(
                name=name,
                module=module_name,
                module_path=module_path,
            ))
            if name and name[0].isupper() and self._is_exported(node):
                components.append({
                    "name": name,
                    "filePath": file_path,
                    "kind": "class",
                    "module": module_name,
                    "exports": True,
                })

        # Function components — function declarations + arrow functions
        # bound to a const exported from the module.
        for node in self._iter(root, "function_declaration"):
            name = self._child_text(node, source, "name")
            if not name or not name[0].isupper():
                continue
            if not self._is_exported(node):
                continue
            components.append({
                "name": name,
                "filePath": file_path,
                "kind": "function",
                "module": module_name,
                "exports": True,
            })

        # `export const Foo = (...) => ...`
        for node in self._iter(root, "lexical_declaration"):
            if not self._is_exported(node):
                continue
            for declarator in self._iter(node, "variable_declarator"):
                name_node = declarator.child_by_field_name("name")
                if name_node is None:
                    continue
                name = self._slice(source, name_node).strip()
                if not name or not name[0].isupper():
                    continue
                value_node = declarator.child_by_field_name("value")
                if value_node is None:
                    continue
                if value_node.type in ("arrow_function", "function_expression"):
                    components.append({
                        "name": name,
                        "filePath": file_path,
                        "kind": "function",
                        "module": module_name,
                        "exports": True,
                    })

        return classes, components

    @staticmethod
    def _is_exported(node: Any) -> bool:
        # tree-sitter-typescript wraps top-level exports in an
        # `export_statement` parent. Walking up one level is enough for
        # the cases we care about; nested `export { Foo }` re-exports
        # are skipped (they don't represent a definition site).
        parent = node.parent
        return parent is not None and parent.type == "export_statement"

    @staticmethod
    def _module_from_path(path: str, source_root_path: str) -> str:
        rel = path
        if source_root_path and source_root_path in path:
            idx = path.index(source_root_path) + len(source_root_path)
            rel = path[idx:].lstrip("/")
        # Group by the deepest package directory's last segment.
        parts = rel.split("/")
        if len(parts) >= 2:
            # parts[-1] is the .java file. parts[-2] is the immediate package.
            return parts[-2]
        return "default"

    @staticmethod
    def _classify_domains(
        classes_by_name: dict[str, _ParsedClass],
    ) -> dict[str, list[str]]:
        out: dict[str, list[str]] = {k: [] for k in _DOMAIN_KEYWORDS}
        out["business"] = []
        out["ui"] = []
        for name, pc in classes_by_name.items():
            lower = name.lower()
            placed = False
            for domain, keywords in _DOMAIN_KEYWORDS.items():
                if any(k in lower for k in keywords):
                    out.setdefault(domain, []).append(name)
                    placed = True
                    break
            if placed:
                continue
            # Fallback by stereotype annotation
            assigned = False
            for ann in pc.annotations:
                if ann in _STEREOTYPE_ANNOTATIONS:
                    out.setdefault(_STEREOTYPE_ANNOTATIONS[ann], []).append(name)
                    assigned = True
                    break
            if not assigned:
                out["business"].append(name)
        return out


# ---------------------------------------------------------------------
# Module-level helpers (used by _parse_method)
# ---------------------------------------------------------------------

_STRING_ARG_RE = re.compile(r'"([^"\\]*(?:\\.[^"\\]*)*)"')
_METHOD_ARG_RE = re.compile(r"method\s*=\s*RequestMethod\.([A-Z]+)")


def _extract_string_arg(args_text: str) -> str | None:
    """Pull the first quoted string argument from an annotation arg list."""
    if not args_text:
        return None
    m = _STRING_ARG_RE.search(args_text)
    return m.group(1) if m else None


def _extract_method_arg(args_text: str) -> str | None:
    """Extract `method=RequestMethod.GET` from a @RequestMapping arg list."""
    if not args_text:
        return None
    m = _METHOD_ARG_RE.search(args_text)
    return m.group(1) if m else None


# ---------------------------------------------------------------------
# Module-level singleton — first call pays the grammar-load latency.
# ---------------------------------------------------------------------

_a1: TreeSitterA1 | None = None


def get_a1() -> TreeSitterA1:
    global _a1
    if _a1 is None:
        _a1 = TreeSitterA1()
    return _a1
