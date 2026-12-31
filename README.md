# Zwada Restaurant Manager

Zwada is a JavaFX desktop application for managing a restaurant. Staff can take orders, record payments and assign deliveries. Managers can maintain the menu, staff records and supplier deliveries.

**Project background**  
Five students developed the original application for COMP333 (Database Systems) at Birzeit University. Omar Khlaif worked with his four teammates on the entity–relationship model, database schema, SQL queries, Java code, JavaFX screens and JDBC integration.

This repository contains an AI-assisted revision of the team project. The revision reorganizes the source and adds local H2 storage, regression tests and the Maven Wrapper.

**Java · JavaFX · JDBC · MySQL 8.4 · H2 · Maven · JUnit 5**

[دليل التشغيل بالعربية](README-AR.md) · [Database model](docs/model.md) · [Test notes](docs/verification.md)

![Three items on a customer order with cash received and change calculated](docs/orders.png)

## Run the application

Use a 64-bit JDK 21 or 25. The included Maven Wrapper downloads Maven 3.9.9 and the required libraries on the first run. Keep the `.mvn` folder and the wrapper scripts next to `pom.xml`.

**Windows**  
Extract the entire source archive and open `run.cmd` from the project folder. To run the tests and start the application manually in PowerShell, use the following commands in the same folder.

```powershell
.\mvnw.cmd clean verify
.\mvnw.cmd javafx:run
```

**Linux and macOS**

```sh
sh mvnw clean verify
sh mvnw javafx:run
```

**Eclipse**  
Choose **File → Import → Maven → Existing Maven Projects** and select the folder containing `pom.xml`. Run the Maven goal `javafx:run` or launch `application.Launcher`. If you already have Maven 3.9 on your path, `mvn javafx:run` is also supported.

If you have the separate Windows x64 application package, start it with `Start-Zwada.cmd`. It includes prebuilt libraries. Close the running app before switching to a source build that uses the same local database.

## Try a sale

1. Create the first administrator on the setup screen. Use **Accounts** to give a cashier a separate login.
2. Select **Sample menu** on the empty order desk or create menu items in **Meals**. The optional samples add three editable dishes.
3. Use **+ Add** to enter a customer. The app selects the new customer's ID, even if another person has the same name.
4. Add two large classic burgers, two lemonades and two regular fries from the sample menu. The total should be **76.50**. Enter **80** in **Received** to see **3.50** in change. Click **Save order**.
5. Open **Order history**, select the order and choose **Open order** to inspect or edit its lines. Select a line to change its quantity or instructions.
6. For delivery, create a job and a section, add an employee and open **Deliveries**. The customer comes from the selected order.

![Order history with the saved sale](docs/history.png)

The app records cash and Visa amounts in one currency. It stores no card details and performs no payment processing. Cancelling an order only updates its recorded status. Handle any financial refund separately.

## Storage

### Local mode

With no database URL set, the app creates `~/.zwada/restaurant-v2.mv.db`. This is a per-user, file-backed H2 database. Close the application before copying the file for backup. Use one running process per local file. Protect the file with normal operating-system access controls. The login protects the UI and is separate from file encryption.

### MySQL mode

Use a **new empty database** with MySQL 8.4, InnoDB and UTF-8. An administrator can run [create-mysql.sql](database/create-mysql.sql) once. Provision a dedicated account with table creation, references, select, insert, update and delete permissions on this database. The app installs [schema.sql](src/main/resources/application/schema.sql) on the first launch. You may instead install the schema manually in the empty database, then give the application only the required data access.

In PowerShell, set these values for the current terminal. The credential prompt asks for the MySQL account, independent of the first app administrator.

```powershell
$credential = Get-Credential
$env:ZWADA_DB_URL = 'jdbc:mysql://127.0.0.1:3306/zwada_v2?connectTimeout=5000&socketTimeout=15000'
$env:ZWADA_DB_USER = $credential.UserName
$env:ZWADA_DB_PASSWORD = $credential.GetNetworkCredential().Password
.\mvnw.cmd javafx:run
```

Use the same environment with the Windows starter if using the packaged build. Close the terminal to remove the session variables. For a remote server, configure trust for its certificate and require identity verification with `sslMode=VERIFY_IDENTITY`. Avoid credentials in source files, JDBC URLs, logs and commits.

The two modes keep independent accounts and data. The project contains no original database dump. Setup checks for a schema marker and refuses a nonempty unrelated database. Migrating an older installation would require its actual table definitions and a backup.

## How the project is organized

| Area | Responsibility |
| --- | --- |
| `Main`, `DashboardController` | Application lifecycle, login, navigation and background work |
| `Accounts` | First administrator, roles, salted PBKDF2 password verification |
| `Directory`, `Catalog`, `RecordEditor` | Validated forms, bound SQL values, stable IDs and row revisions |
| `OrderController`, `OrderService` | Cart, history, exact money calculations and transactional order changes |
| `DBConnection` | Connection ownership, initialization and commit or rollback |
| `src/test/java/application` | Database tests and JavaFX end-to-end regression tests |

The bundled food illustration comes from the original coursework assets. The screenshots show synthetic records.
