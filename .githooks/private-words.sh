#!/bin/sh
# Reads text, and fails if it has one of the private words. The list is not in the repository, because it would
# publish the words. It has one word or phrase on each line.
list="$(git rev-parse --git-common-dir)/info/private-words"
if [ ! -f "$list" ]; then
	echo "The list of private words does not exist: $list" >&2
	echo "Create it with one word on each line: employers, applications, hosts, people." >&2
	exit 1
fi
# An empty line matches all text, so grep must not see one.
words=$(tr -d '\r' < "$list" | grep -v '^[[:space:]]*$')
if [ -n "$words" ] && found=$(grep -n -i -F -e "$words"); then
	echo "Private words in $1. Use neutral words instead:" >&2
	echo "$found" >&2
	exit 1
fi
