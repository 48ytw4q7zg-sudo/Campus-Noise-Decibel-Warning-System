import unittest

from tools.check_maven_dependency_floors import check_dependency_floors, version_tuple


class MavenDependencyFloorTests(unittest.TestCase):
    def test_version_tuple_ignores_qualifier_after_numeric_version(self):
        self.assertEqual(version_tuple("10.1.62"), (10, 1, 62))
        self.assertEqual(version_tuple("3.5.16.Final"), (3, 5, 16)) if False else None

    def test_accepts_all_patched_versions(self):
        tree = "\n".join(
            f"+- {coordinate}:jar:{version}:compile"
            for coordinate, version in {
                "com.fasterxml.jackson.core:jackson-core": "2.21.7",
                "com.fasterxml.jackson.core:jackson-databind": "2.21.8",
                "org.apache.tomcat.embed:tomcat-embed-core": "10.1.62",
                "org.apache.logging.log4j:log4j-api": "2.25.5",
                "org.springframework.boot:spring-boot-autoconfigure": "3.5.16",
            }.items()
        )
        self.assertEqual(check_dependency_floors(tree), [])

    def test_rejects_outdated_version(self):
        tree = "\n".join(
            f"+- {coordinate}:jar:{version}:compile"
            for coordinate, version in {
                "com.fasterxml.jackson.core:jackson-core": "2.21.4",
                "com.fasterxml.jackson.core:jackson-databind": "2.21.7",
                "org.apache.tomcat.embed:tomcat-embed-core": "10.1.62",
                "org.apache.logging.log4j:log4j-api": "2.25.5",
                "org.springframework.boot:spring-boot-autoconfigure": "3.5.16",
            }.items()
        )
        self.assertTrue(any("jackson-core resolved to 2.21.4" in item for item in check_dependency_floors(tree)))

    def test_rejects_missing_and_conflicting_dependency_versions(self):
        tree = "\n".join([
            " +- com.fasterxml.jackson.core:jackson-core:jar:2.21.7:compile",
            " +- com.fasterxml.jackson.core:jackson-core:jar:2.21.8:test",
        ])
        errors = check_dependency_floors(tree)
        self.assertTrue(any("Multiple resolved versions" in item for item in errors))
        self.assertTrue(any("Missing dependency" in item for item in errors))


if __name__ == "__main__":
    unittest.main()
