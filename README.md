
# Tomato Live — Food Delivery Backend

Tomato Live is a food delivery backend application built using Java and Spring Boot.

The project focuses on managing customers, restaurants, riders, orders, payments, automatic rider dispatch, and live order tracking.

## 1. Technology Stack

| Technology | Purpose |
|---|---|
| Java 25 | Programming language |
| Spring Boot 4.2.0 | Backend framework |
| Maven | Dependency management and build tool |
| Spring Web | Creating REST APIs |
| Spring Data JPA | Database operations |
| Spring Security | Application security |
| JWT | Token-based authentication |
| MySQL | Relational database |
| Flyway | Database migrations |
| Redis | Caching, rider locations and live tracking |
| Redis Pub/Sub | Sending tracking updates |
| RabbitMQ | Asynchronous communication |
| Server-Sent Events (SSE) | Live order tracking |
| Docker | Application containerization |
| Render | Backend deployment |
| Git and GitHub | Version control and source code hosting |

## 2. Development Tools

| Tool | Purpose |
|---|---|
| IntelliJ IDEA | Java development |
| Postman | Testing REST APIs |
| MySQL client | Managing database |
| Redis CLI / Upstash Dashboard | Managing Redis |
| RabbitMQ Management Dashboard / CloudAMQP | Managing queues and messages |
| Docker Desktop | Building and testing Docker images |
| Git | Version control |
| GitHub | Source code repository |
| Render Dashboard | Backend deployment |

## 3. Project Architecture

The application follows a modular monolithic architecture.

Main modules:

- **Authentication:** User login, registration and security.
- **Customer:** Customer-related operations.
- **Restaurant:** Restaurant information and management.
- **Rider:** Rider information and availability.
- **Order:** Order creation and order status management.
- **Payment:** Payment processing and verification.
- **Dispatch:** Automatic rider assignment.
- **Tracking:** Live rider location and order tracking.
- **Notification:** Sending application notifications.

## 4. Infrastructure

### MySQL

MySQL stores permanent application data.

Database name:

`tomato_live_db`

### Redis

Redis is used for:

- Storing frequently accessed data.
- Maintaining rider location information.
- Finding nearby available riders using GEO operations.
- Publishing live tracking updates through Pub/Sub.

### RabbitMQ

RabbitMQ is used for asynchronous event processing.

It helps different application components communicate without waiting for each other.

The application uses a dedicated virtual host:

`tomato_live`

### Live Tracking

The live tracking flow uses:

1. Rider sends location updates through a REST API.
2. Backend updates the rider's location in Redis.
3. Redis Pub/Sub distributes tracking updates.
4. Backend sends updates to customers using SSE.
5. Customer receives live location updates.

## 5. API Documentation

### Base URLs

| Environment | Base URL |
|---|---|
| Local | `http://localhost:8080` |
| Production | `https://YOUR-RENDER-SERVICE-URL` |

Replace the production URL with the actual Render service URL after deployment.

### Health Check APIs

| Method | Endpoint | Purpose |
|---|---|---|
| GET | `/actuator/health` | Checks application health |
| GET | `/actuator/info` | Displays application information |

### Application APIs

The following API groups are part of the project. Exact controller mappings should be added after checking the implemented controllers.

| Module | API purpose |
|---|---|
| Authentication | Register, login and authentication |
| Customer | Customer profile management |
| Restaurant | Restaurant information |
| Rider | Rider registration, availability and location |
| Order | Create and manage orders |
| Payment | Initiate and verify payments |
| Dispatch | Find and assign available riders |
| Tracking | Receive live order tracking updates |
| Notification | Application notifications |

### Live Tracking API

The live tracking implementation uses REST and Server-Sent Events (SSE), not WebSocket.

Exact REST and SSE endpoint paths will be documented from the controller mappings.

## 6. Configuration

The application uses `application.properties` for configuration.

Sensitive production values are supplied through environment variables.

Important environment variables:

| Variable | Purpose |
|---|---|
| `PORT` | Application server port |
| `DB_URL` | MySQL JDBC connection URL |
| `DB_USERNAME` | Database username |
| `DB_PASSWORD` | Database password |
| `REDIS_HOST` | Redis hostname |
| `REDIS_PORT` | Redis port |
| `REDIS_PASSWORD` | Redis password |
| `RABBITMQ_HOST` | RabbitMQ hostname |
| `RABBITMQ_PORT` | RabbitMQ connection port |
| `RABBITMQ_USERNAME` | RabbitMQ username |
| `RABBITMQ_PASSWORD` | RabbitMQ password |
| `RABBITMQ_VHOST` | RabbitMQ virtual host |
| `JWT_SECRET` | JWT signing secret |

**Security:** Never commit passwords, tokens, database credentials or JWT secrets to GitHub.

## 7. Run the Project Locally

### Prerequisites

- Java 25
- Maven
- MySQL
- Redis
- RabbitMQ

### Clone the Repository

```bash
git clone YOUR_GITHUB_REPOSITORY_URL
cd tomato-live
```

### Run the Application

On Windows PowerShell:

```powershell
.\mvnw.cmd clean install
```

Start the application:

```powershell
.\mvnw.cmd spring-boot:run
```

The local backend runs at:

`http://localhost:8080`

## 8. Docker

The project uses Docker to package the Spring Boot application.

Build the Docker image:

```bash
docker build -t tomato-live .
```

Run the container:

```bash
docker run -p 8080:8080 tomato-live
```

## 9. Deployment

The backend is deployed using Render.

Deployment workflow:

1. Push source code to GitHub.
2. Connect the GitHub repository to Render.
3. Render builds the Docker image.
4. Render starts the Spring Boot application.
5. Configure remote MySQL, Redis and RabbitMQ credentials using environment variables.
6. Test the deployed application using its production URL.

## 10. Project Goals

- Build a complete food delivery backend.
- Implement secure authentication.
- Manage orders and payments.
- Automatically assign nearby available riders.
- Process events asynchronously using RabbitMQ.
- Track rider locations in real time.
- Use Redis for fast location and tracking operations.
- Deploy the application using Docker and Render.

---

**Project:** Tomato Live  
**Backend:** Java 25 + Spring Boot  
**Build Tool:** Maven  
**Architecture:** Modular Monolith
