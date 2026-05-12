# FIS — Ordering System (OS)

## 1. Project Introduction

**Custom website development ordering platform** for small and medium-sized businesses, built by a professional outsource software team.

## 2. Overview

The FIS project aims to build a web platform that allows customers to easily order and track their entire website development process — from initial idea to finished product — through a transparent, systematic workflow.

## 3. Order Process

1. **Requirements gathering** — The customer describes their needs, goals, and desired website features.
2. **Design & Proposal** — The team designs the UI/UX and presents a demo for the customer to review.
3. **Confirmation & Sign-off** — The customer approves the design before development begins.
4. **Development & Deployment** — The technical team fully implements the approved design.
5. **Handover** — The completed product is delivered along with documentation and usage guides.

## 4. Add-on Services

- **Hosting & Server** — Consulting and infrastructure support suited to the business's scale.
- **Maintenance & Technical Support** — Post-handover support to ensure continuous system operation.

## 5. Target Customers

Small and medium-sized enterprises (SMEs) that need to build or upgrade their online presence but do not have an internal technical team.


## 6. Project Structure

```
controller/   # REST controllers (@RestController)
service/      # Business logic interfaces + implementations
repository/   # Spring Data JPA repositories
entity/       # JPA entities (@Entity)
dto/          # Request/response DTOs
config/       # Spring configuration classes (Security, etc.)
exception/    # Custom exceptions + global error handler
```

## 8. Common Commands

```bash
# Build and run tests
./mvnw clean verify

# Run the application (dev)
./mvnw spring-boot:run

# Package (skip tests)
./mvnw clean package -DskipTests
```

## 9. Conventions
- Write javadoc comments for all public methods and classes with author is `Claude Code`
- Use camelCase for variable and method names, and PascalCase for class names.
- Logging for logic function at the beginning and end with format `functionName - start` and `functionName - end`

## 10. Do Not
- Create a function longer than 150 lines
- Add dependency without asking
- Push code without asking
