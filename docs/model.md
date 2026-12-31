# Database model

[Physical schema](../src/main/resources/application/schema.sql) · [Run the app](../README.md)

The submitted conceptual model uses names as some of its keys. This implementation gives each editable row a stable numeric ID. Two customers may share a name. Meal name and size identify a menu variant together.

## Orders and delivery

```mermaid
erDiagram
    CUSTOMER ||--o{ ORDERS : places
    ORDERS ||--|{ ORDER_MEAL : contains
    MEAL ||--o{ ORDER_MEAL : appears_in
    MEAL ||--o{ MEAL_CATEGORY : has
    ORDERS ||--o| DELIVERY : has
    EMPLOYEE ||--o{ DELIVERY : handles
```

- Each order references one customer. A delivery references an employee and one order. Joining through the order yields the customer, so a conflicting customer ID cannot be entered. One current delivery record per order may be updated on reassignment.
- Delivery date must be on or after the order date. Resolve a delivery before cancelling its order or moving the order to a different customer. Order preparation and delivery progress have separate statuses.
- A meal may have multiple category labels. Menu type is the separate selection from the original meal form. Photos are optional binary data, limited to 2 MiB per upload.
- A line keeps its own meal name, size, unit price and notes. This preserves past prices after a menu change and allows the same item with different instructions. The database calculates each subtotal. The service computes the header total from all lines using decimal arithmetic.
- The service commits the order and every line in one transaction. Removing a referenced menu item or customer is blocked. Deleting an order removes its lines. Only an administrator can delete an order.

## People and supplies

```mermaid
erDiagram
    JOB ||--o{ EMPLOYEE : defines
    RESTAURANT_SECTION ||--o{ EMPLOYEE : groups
    EMPLOYEE ||--o{ EMPLOYEE_PHONE : has
    SUPPLIER ||--o{ SUPPLIER_PHONE : has
    SUPPLIER ||--o{ SUPPLY : provides
    RESTAURANT_SECTION ||--o{ SUPPLY : receives
```

- Employees can share a job. This follows the assignment form in the original application. The section worker count is a query over employee records.
- Each phone entry has a unique owner/number pair and its own ID. Deleting a person or supplier removes the owner's phone entries. References from deliveries and supplies prevent deletion of their parents.
- Item, quantity and date belong to each supply event. A supplier can supply several sections and a section can receive several suppliers.
- Two additional tables hold application logins and schema metadata. An application login is independent of the employee directory. The first account is an administrator. Staff accounts can handle customers, deliveries and orders. They cannot delete orders or administer accounts, staff, suppliers or the menu.
- Edits use a revision column to reject stale forms. The version row also serializes first-account creation. The current release includes no historical data migration.
