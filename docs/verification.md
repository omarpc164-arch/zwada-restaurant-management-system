# Repair and verification notes

This is a substantial refactor of the COMP333 JavaFX project. The old Eclipse build used machine-specific resources and several incompatible controllers. The new Maven layout keeps JavaFX, FXML, JDBC and the original restaurant workflows. Shared list and form code replaces duplicate screens.

| Area | Change | Regression check |
| --- | --- | --- |
| Startup | Resolve FXML, CSS and images from the application classpath | Load both screens and every directory under JavaFX |
| Identity | One persisted user store, first-run administrator, role checks, salted password hashes | Restart with a file database, attempt duplicate and simultaneous signups, try staff restrictions |
| Orders | One transactional write for the header and line items | Make the second line fail on insert and edit, compare the stored order before and after |
| Payment | Use decimal totals for the full cart and distinguish due from change | Exercise two-unit portions of three dishes, partial payment, excess cash and excess card payment |
| History | Save each price at purchase and reject outdated row revisions | Edit after a menu change, try a stale edit and delete |
| Records | Use numeric references, one ID per phone, bound values and stored image bytes | Test identical names, Arabic text, apostrophes, multiple phones and JPEG data |
| Relationships | Add missing sections, supplier links, supplies and category forms | Create records through the JavaFX controls and test constraints |
| Delivery | Derive the customer from the order | Reject an early delivery, a cancelled order and a conflicting customer |
| Layout | Scroll long forms and keep checkout accessible | Render at 1220 × 698 and 960 × 635 and check the save button position |

## Reproduce

```sh
mvn clean verify
mvn -Dzwada.screenshots=true -Dtest=DesktopTest test
```

The second command writes screenshots to `target/screenshots`. Tests use isolated in-memory and temporary file databases. They do not use the MySQL credentials from the application environment.

## Verification boundary

- The packaged source passed 16 JUnit tests on Linux with OpenJDK 25, Maven 3.9.9 and H2 2.3.232. One of the tests is a multi-step JavaFX workflow using Monocle. The launcher and Maven JavaFX goal were also exercised with a headless Linux display.
- A separate MySQL Community 8.4.13 initialization run executed the schema and SQL checks for totals, phone isolation, delivery joins, rollback, section counts and cascading line deletion. The environment prevented a normal MySQL listener from starting. A live Connector/J session with the UI still needs verification on a MySQL host.
- Windows JavaFX modules are supplied separately in the Windows distribution. The Windows launcher was assembled and checked on Linux. Native Windows execution and the OS file chooser remain unverified.
- This release contains a clean schema and no legacy credentials, customer records or import utility. There is no external card processor, refund operation or automatic backup.
