#!/bin/sh
# Imports course files into an OpenMRS server and publishes each course.
#
# Usage: OPENMRS_USER=admin OPENMRS_PASSWORD=... scripts/dev/import-courses.sh FILE...
# OPENMRS_URL defaults to http://localhost:8080/openmrs.
set -eu

url=${OPENMRS_URL:-http://localhost:8080/openmrs}
user=${OPENMRS_USER:?Set OPENMRS_USER}
password=${OPENMRS_PASSWORD:?Set OPENMRS_PASSWORD}
if [ $# -eq 0 ]; then
	echo "Usage: $0 FILE..." >&2
	exit 2
fi

# Quotes a value for a curl config file or a form field: backslashes and double quotes get a backslash.
quote() {
	printf '"%s"' "$(printf '%s' "$1" | sed 's/[\\"]/\\&/g')"
}

# The credentials go to curl on standard input, so that they do not show in the process list.
request() {
	printf 'user = %s\n' "$(quote "$user:$password")" | curl --config - --silent --show-error --fail-with-body "$@"
}

for file in "$@"; do
	if ! response=$(request --form "file=@$(quote "$file")" "$url/ws/rest/v1/training/coursearchive"); then
		echo "$file: $response" >&2
		exit 1
	fi
	uuid=$(printf '%s' "$response" | sed -n 's/.*"uuid":"\([^"]*\)".*/\1/p')
	request --header 'Content-Type: application/json' --data '{"published": true}' \
		"$url/ws/rest/v1/training/course/$uuid" >/dev/null
	echo "Imported and published $file"
done
