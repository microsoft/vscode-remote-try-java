# Java coding standards

Java production and test code follows the [Google Java Style Guide](https://google.github.io/styleguide/javaguide.html).

The Maven build enforces the Checkstyle `google_checks.xml` rules on both production and test sources during `mvn verify`. Run that command before submitting Java changes; style violations fail the build.
