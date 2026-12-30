{{/* Small pieces that several files use. A file that starts with _ creates nothing itself. */}}

{{/* Labels are how Kubernetes finds things. Call it with (list . "backend"). */}}
{{- define "finedge.selector" -}}
app.kubernetes.io/instance: {{ (index . 0).Release.Name }}
app.kubernetes.io/name: {{ index . 1 }}
{{- end }}

{{- define "finedge.labels" -}}
{{ include "finedge.selector" . }}
app.kubernetes.io/part-of: finedge
app.kubernetes.io/managed-by: {{ (index . 0).Release.Service }}
helm.sh/chart: {{ (index . 0).Chart.Name }}-{{ (index . 0).Chart.Version }}
{{- end }}

{{/* Settings every pod gets. */}}
{{- define "finedge.pod" -}}
# Otherwise Kubernetes adds variables such as KAFKA_PORT=tcp://10.96.0.7:9092 for every Service,
# and both our application.yml and the Kafka image would read them as their own settings.
enableServiceLinks: false
automountServiceAccountToken: false   # no pod of ours needs to talk to Kubernetes itself
{{- with .Values.imagePullSecrets }}
imagePullSecrets: {{ toYaml . | nindent 2 }}
{{- end }}
{{- end }}

{{/* Someone who breaks into a container gets no extra rights. */}}
{{- define "finedge.locked" -}}
securityContext:
  allowPrivilegeEscalation: false
  capabilities: { drop: [ALL] }
{{- end }}

{{- define "finedge.tag" -}}
{{ .Values.imageTag | default .Chart.AppVersion }}
{{- end }}
