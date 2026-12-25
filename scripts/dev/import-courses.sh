#!/bin/sh
# Imports courses into an OpenMRS server and publishes each course.
#
# Usage: OPENMRS_USER=admin OPENMRS_PASSWORD=... scripts/dev/import-courses.sh COURSE...
# A COURSE is an exported file, or a folder with the course.json and media of an exported ZIP file, which needs zip.
# OPENMRS_URL defaults to http://localhost:8080/openmrs.
set -eu

url=${OPENMRS_URL:-http://localhost:8080/openmrs}
user=${OPENMRS_USER:?Set OPENMRS_USER}
password=${OPENMRS_PASSWORD:?Set OPENMRS_PASSWORD}
if [ $# -eq 0 ]; then
	echo "Usage: $0 COURSE..." >&2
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

# Stops with the server's message, without the stack trace after it.
fail() {
	printf '%s: %s\n' "$1" "$2" | sed 's/{"error":{"message":"\(.*\)","code":.*/\1/' >&2
	exit 1
}

archives=$(mktemp -d)
trap 'rm -r "$archives"' EXIT

for course in "$@"; do
	file=$course
	if [ -d "$course" ]; then
		file=$archives/$(basename "$course").zip
		# The server reads course.json first.
		(cd "$course" && zip --quiet --recurse-paths - course.json media) >"$file"
	fi
	response=$(request --form "file=@$(quote "$file")" "$url/ws/rest/v1/training/coursearchive") || fail "$course" "$response"
	uuid=$(printf '%s' "$response" | sed -n 's/.*"uuid":"\([^"]*\)".*/\1/p')
	response=$(request --header 'Content-Type: application/json' --data '{"published": true}' \
		"$url/ws/rest/v1/training/course/$uuid") || fail "$course" "$response"
	echo "Imported and published $course"
done
