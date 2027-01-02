"""Fail CI when the resolved Spring Boot dependency graph regresses below patched floors."""
from __future__ import annotations

import sys
from pathlib import Path

FLOORS = {
    "com.fasterxml.jackson.core:jackson-core": "2.21.7",
    "com.fasterxml.jackson.core:jackson-databind": "2.21.7",
    "org.apache.tomcat.embed:tomcat-embed-core": "10.1.62",
    "org.apache.logging.log4j:log4j-api": "2.25.5",
    "org.springframework.boot:spring-boot-autoconfigure": "3.5.16",
}


def version_tuple(value: str) -> tuple[int, ...]:
    numeric = value.split("+", 1)[0].split("-", 1)[0]
    parts = numeric.split(".")
    if not parts or any(not part.isdigit() for part in parts):
        raise ValueError(f"Unsupported version format: {value}")
    return tuple(int(part) for part in parts)


def resolved_versions(tree: str, coordinate: str) -> set[str]:
    versions: set[str] = set()
    for line in tree.splitlines():
        for token in line.split():
            pieces = token.strip("|+\\-").split(":")
            if len(pieces) >= 5 and ":".join(pieces[:2]) == coordinate and pieces[2] in {"jar", "pom"}:
                versions.add(pieces[3])
    return versions


def check_dependency_floors(tree: str) -> list[str]:
    errors: list[str] = []
    for coordinate, minimum in FLOORS.items():
        versions = resolved_versions(tree, coordinate)
        if not versions:
            errors.append(f"Missing dependency from resolved graph: {coordinate}")
            continue
        if len(versions) != 1:
            errors.append(f"Multiple resolved versions for {coordinate}: {sorted(versions)}")
            continue
        actual = next(iter(versions))
        try:
            if version_tuple(actual) < version_tuple(minimum):
                errors.append(f"{coordinate} resolved to {actual}; requires >= {minimum}")
        except ValueError as error:
            errors.append(str(error))
    return errors


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: check_maven_dependency_floors.py <dependency-tree.txt>", file=sys.stderr)
        return 2
    tree_path = Path(sys.argv[1])
    try:
        tree = tree_path.read_text(encoding="utf-8")
    except OSError as error:
        print(f"Cannot read Maven dependency tree: {error}", file=sys.stderr)
        return 2
    errors = check_dependency_floors(tree)
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"All {len(FLOORS)} Maven dependency floors are satisfied.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
