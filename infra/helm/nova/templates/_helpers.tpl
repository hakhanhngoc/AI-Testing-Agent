{{/* Common labels applied to every resource. */}}
{{- define "nova.labels" -}}
helm.sh/chart: {{ printf "%s-%s" .Chart.Name .Chart.Version }}
app.kubernetes.io/name: {{ .Chart.Name }}
app.kubernetes.io/instance: {{ .Release.Name }}
app.kubernetes.io/version: {{ .Chart.AppVersion | quote }}
app.kubernetes.io/managed-by: {{ .Release.Service }}
{{- end -}}

{{/* Per-component selector labels. Argument: component name. */}}
{{- define "nova.selectorLabels" -}}
app.kubernetes.io/name: {{ .root.Chart.Name }}
app.kubernetes.io/instance: {{ .root.Release.Name }}
app.kubernetes.io/component: {{ .component }}
{{- end -}}

{{/* Compose an image ref. Argument: dict {root, image, tag} */}}
{{- define "nova.image" -}}
{{- $reg := .root.Values.image.registry -}}
{{ printf "%s/%s:%s" $reg .image .tag }}
{{- end -}}

{{/* Resolve a secret-keyed env entry. Argument: key (must exist in secrets.keys map). */}}
{{- define "nova.secretEnv" -}}
{{- $name := index .root.Values.secrets.keys .key -}}
- name: {{ .envVar }}
  valueFrom:
    secretKeyRef:
      name: {{ .root.Values.secrets.existing }}
      key: {{ $name }}
{{- end -}}
