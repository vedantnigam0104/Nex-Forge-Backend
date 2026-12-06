# ⚡ Nex Forge

<p align="center">
  **An Intelligent AI Developer Platform Powered by LLMs, RAG, and AI Tool Orchestration.**
</p>

<p align="center">
  Built with Java 21, Spring Boot, LangChain4j, Ollama, PostgreSQL, and Retrieval-Augmented Generation (RAG).
</p>

---

## 🚀 Overview

**Nex Forge** is an AI-powered developer assistance platform designed to make software development more intelligent, efficient, and accessible.

It combines modern backend engineering with Large Language Models (LLMs), AI orchestration, and Retrieval-Augmented Generation (RAG) to provide contextual programming assistance, code debugging, technical explanations, document intelligence, and automated developer utilities.

The platform leverages **Java, Spring Boot, LangChain4j, Ollama, and PostgreSQL** to build an extensible AI backend.

Its AI architecture focuses on:

- **LLM Integration:** Connecting locally hosted language models through Ollama.
- **LangChain:** Using LangChain4j for model integration, embeddings, conversation memory, and AI tool execution.
- **RAG (Retrieval-Augmented Generation):** Retrieving relevant document context using embeddings and vector similarity search.
- **AI Orchestration:** Designing extensible workflows around LangGraph concepts and Spring AI integration.
- **Spring AI:** A potential extension for integrating Spring-native AI abstractions and model providers.

Nex Forge aims to go beyond traditional chatbot functionality by combining conversational intelligence, document retrieval, persistent context, and intelligent tool execution.

## ✨ Key Features

### 🧠 AI-Powered Developer Assistant

- Intelligent programming assistance using locally hosted LLMs.
- Code debugging and error analysis.
- Technical concept explanations.
- Java and Spring Boot development assistance.
- Configurable assistant roles and system prompts.
- Context-aware conversational responses.

### 🔗 AI Integration with LangChain4j

- Integration with Ollama chat models.
- LLM-powered tool calling.
- Conversation memory management.
- Embedding generation.
- Document segmentation and processing.
- AI service orchestration through LangChain4j.

### 📚 Retrieval-Augmented Generation (RAG)

Implemented a document-aware retrieval pipeline that allows the AI assistant to retrieve relevant information from uploaded PDF documents.

**RAG Pipeline:**

1. **Document Upload:** Users upload PDF documents.
2. **Text Extraction:** Apache PDFBox extracts document content page by page.
3. **Document Chunking:** LangChain4j recursively splits extracted text into manageable chunks with configurable overlap.
4. **Embedding Generation:** Ollama generates vector embeddings using the configured embedding model.
5. **Vector Storage:** Document chunks and their embeddings are persisted in PostgreSQL.
6. **Similarity Search:** Query embeddings are compared with stored document embeddings.
7. **Context Retrieval:** Relevant document chunks are selected using similarity scoring and configurable thresholds.
8. **LLM Generation:** Retrieved context is supplied to the language model to generate context-aware responses.

**RAG capabilities:**
- PDF document processing.
- Configurable chunk size and overlap.
- Semantic vector similarity search.
- Top-K document retrieval.
- Document ownership validation.
- Conversation-specific document selection.

### 🛠️ Intelligent Tool Calling

Nex Forge supports AI-driven tool execution, allowing the language model to decide when a utility should be invoked instead of attempting every operation through natural-language generation.

Available tool categories include:

| Tool | Functionality |
|---|---|
| Math Tool | Mathematical calculations |
| Date-Time Tool | Date and time operations |
| Encoding Tool | Encoding and decoding utilities |
| JSON Tool | JSON formatting and processing |
| Regex Tool | Regular expression utilities |
| Network Tool | Network-related utilities |
| Cron Tool | Cron expression utilities |
| Text Tool | Text processing |
| Tool Router | Tool selection and routing |

**Tool execution workflow:**

1. The user submits a request.
2. The LLM determines whether a tool is required.
3. The tool registry provides the available tools.
4. The model selects and invokes the appropriate tool.
5. LangChain4j manages the tool execution cycle.
6. The final result is returned to the user.

### 🔐 Authentication and Security

- Firebase Admin SDK integration.
- Google Sign-In authentication.
- JWT-based authentication.
- Access token and refresh token management.
- Refresh token rotation.
- Token revocation and logout.
- Spring Security integration.
- User-specific document access control.

### 💾 Persistent Data Management

PostgreSQL is used to persist application data, including:

- User information.
- Conversations.
- Chat messages.
- Uploaded document metadata.
- Document chunks.
- Vector embeddings.
- Refresh tokens.

### ⚙️ Configurable AI Experience

- Multiple assistant roles.
- Programming language preferences.
- Experience-level configuration.
- Customizable response styles.
- Conversation memory controls.
- Optional RAG and tool-calling workflows.

---

## 🛠️ Technology Stack

| Category | Technologies |
|---|---|
| Language | Java 21 |
| Backend Framework | Spring Boot |
| Security | Spring Security, JWT |
| AI Framework | LangChain4j |
| AI Model Runtime | Ollama |
| Chat Models | Ollama-hosted LLMs |
| Embedding Model | nomic-embed-text |
| AI Architecture | RAG, tool calling, orchestration |
| Vector Storage | PostgreSQL |
| ORM | Spring Data JPA, Hibernate |
| Authentication | Firebase Admin SDK |
| PDF Processing | Apache PDFBox |
| Build Tool | Maven |
| API Architecture | REST APIs |
| Containerization | Dockerfile |

### AI Ecosystem and Extensibility

| Technology | Role |
|---|---|
| LangChain4j | Current Java LLM integration and AI services |
| RAG | Implemented document retrieval architecture |
| Ollama | Local LLM and embedding inference |
| LangGraph | Planned advanced stateful AI workflow orchestration |
| Spring AI | Planned Spring-native AI integration |

---

## 🏗️ System Architecture

Nex Forge follows a layered backend architecture built around Spring Boot and modular service components.

```mermaid
flowchart TD
    U[Client Application] --> API[Spring Boot REST API]

    API --> SEC[Spring Security + JWT]
    API --> AUTH[Authentication Services]
    API --> CHAT[Chat Service]

    AUTH --> FB[Firebase Admin SDK]
    AUTH --> DB[(PostgreSQL)]

    CHAT --> PROMPT[Prompt Service]
    CHAT --> RAG[RAG Service]
    CHAT --> TOOLS[Tool Calling Service]

    RAG --> PDF[PDF Processing]
    PDF --> CHUNK[Document Chunking]
    CHUNK --> EMB[Embedding Service]
    EMB --> VS[Vector Store Service]

    VS --> DB

    TOOLS --> REG[Tool Registry]
    REG --> UTIL[Developer Utilities]

    PROMPT --> LLM[Ollama LLM]
    RAG --> LLM
    TOOLS --> LLM

    LLM --> CHAT
    CHAT --> API
    API --> U
```

### Backend Architecture

The application follows separation of concerns through dedicated packages.

| Layer | Responsibility |
|---|---|
| Controllers | REST API request handling |
| Services | Business logic and AI workflows |
| Repositories | Database access |
| Entities | Persistent data models |
| DTOs | API request and response objects |
| Config | Security, Firebase, and AI configuration |
| Auth | Authentication and authorization |
| Tools | AI-accessible utility implementations |
| Enums | Application roles and message types |

---

## 📂 Project Structure

```text
backend/
│
└── developer-assistant/
    │
    ├── src/
    │   ├── main/
    │   │   ├── java/com/aiassistant/
    │   │   │   │
    │   │   │   ├── auth/
    │   │   │   │   ├── CurrentUser.java
    │   │   │   │   ├── JwtService.java
    │   │   │   │   └── JwtAuthenticationFilter.java
    │   │   │   │
    │   │   │   ├── config/
    │   │   │   │   ├── SecurityConfig.java
    │   │   │   │   ├── FirebaseConfig.java
    │   │   │   │   ├── Ollamaconfig.java
    │   │   │   │   └── EmbeddingConfig.java
    │   │   │   │
    │   │   │   ├── controller/
    │   │   │   │   ├── AuthController.java
    │   │   │   │   ├── ChatController.java
    │   │   │   │   ├── ConversationController.java
    │   │   │   │   ├── DocumentController.java
    │   │   │   │   ├── HealthController.java
    │   │   │   │   └── ToolController.java
    │   │   │   │
    │   │   │   ├── dto/
    │   │   │   ├── entity/
    │   │   │   ├── enums/
    │   │   │   ├── repository/
    │   │   │   │
    │   │   │   ├── service/
    │   │   │   │   ├── ChatService.java
    │   │   │   │   ├── RagService.java
    │   │   │   │   ├── EmbeddingService.java
    │   │   │   │   ├── VectorStoreService.java
    │   │   │   │   ├── DocumentService.java
    │   │   │   │   ├── ToolCallingService.java
    │   │   │   │   └── PromptService.java
    │   │   │   │
    │   │   │   └── tool/
    │   │   │       ├── MathTool.java
    │   │   │       ├── DateTimeTool.java
    │   │   │       ├── EncodingTool.java
    │   │   │       ├── JsonTool.java
    │   │   │       ├── RegexTool.java
    │   │   │       ├── NetworkTool.java
    │   │   │       ├── CronTool.java
    │   │   │       └── TextTool.java
    │   │   │
    │   │   └── resources/
    │   │       ├── prompts/
    │   │       ├── application.properties
    │   │       └── application-local.properties
    │   │
    │   ├── test/
    │   ├── pom.xml
    │   └── DockerFile
    │
    └── README.md
```

---

## 🔌 REST API Documentation

The backend exposes REST endpoints for authentication, conversations, AI interactions, document management, and system health.

### Authentication APIs

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/auth/register` | Register a new user |
| POST | `/api/auth/login` | Authenticate using email and password |
| POST | `/api/auth/google` | Google Sign-In authentication |
| POST | `/api/auth/refresh` | Refresh access and refresh tokens |
| POST | `/api/auth/logout` | Revoke refresh token |
| POST | `/api/auth/logout-all` | Revoke all user refresh tokens |

### Chat APIs

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/chat` | Submit a message to the AI assistant |
| DELETE | `/api/chat/{chatId}` | Clear conversation memory |

### Conversation APIs

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/conversations` | Retrieve authenticated user's conversations |

### Document APIs

| Method | Endpoint | Description |
|---|---|---|
| POST | `/api/documents/upload` | Upload and process PDF documents |
| GET | `/api/documents/{documentId}/chunks` | Retrieve document chunks |
| GET | `/api/documents/search` | Perform semantic document search |

### Utility APIs

| Method | Endpoint | Description |
|---|---|---|
| GET | `/api/tools` | Retrieve available AI tools |
| GET | `/api/health` | Check backend and Ollama availability |

---

## 🚀 Getting Started

Follow these instructions to run Nex Forge locally.

### Prerequisites

Make sure the following are installed:

- Java 21
- Maven
- PostgreSQL
- Ollama
- Git
- Firebase project with Authentication enabled

### 1. Clone the Repository

```bash
git clone https://github.com/vedantnigam0104/Vedant-AI-Assistant.git

cd Vedant-AI-Assistant/backend/developer-assistant
```

### 2. Configure PostgreSQL

Create a PostgreSQL database:

```sql
CREATE DATABASE nex_forge;
```

Configure the following environment variables:

```env
DB_URL=jdbc:postgresql://localhost:5432/nex_forge
DB_USERNAME=your_username
DB_PASSWORD=your_password
```

### 3. Configure Firebase

1. Open the Firebase Console.
2. Select your Firebase project.
3. Enable Google Sign-In under Authentication.
4. Generate a Firebase Admin SDK service account credential.
5. Configure the backend to access the credentials securely.

Never commit Firebase service-account JSON files to GitHub.

### 4. Configure Ollama

Install Ollama and download the required models:

```bash
ollama pull qwen2.5-coder:1.5b

ollama pull qwen2.5:3b

ollama pull nomic-embed-text
```

Start the Ollama service:

```bash
ollama serve
```

The backend uses configurable model names and an Ollama base URL. Make sure these match your local Ollama setup.

### 5. Configure Application Properties

Update `application.properties` or provide the corresponding environment variables.

Important configuration values include:

```properties
server.port=8081

ollama.base-url=http://localhost:11434

ollama.model-name=qwen2.5-coder:1.5b

ollama.tool-model-name=qwen2.5:3b

ollama.embedding.model=nomic-embed-text

rag.chunk-size=1200

rag.chunk-overlap=200

rag.similarity-threshold=0.35
```

Configure Firebase credentials, database connectivity, and CORS origins according to your environment.

### 6. Run the Backend

Using Maven Wrapper:

**Windows:**

```bash
mvnw.cmd spring-boot:run
```

**Linux / macOS:**

```bash
./mvnw spring-boot:run
```

The backend will start at:

```text
http://localhost:8081
```

### 7. Verify Backend Health

Open:

```text
http://localhost:8081/api/health
```

The health endpoint reports backend status, Ollama connectivity, and availability of the configured chat and tool models.

---

## ⚙️ Configuration Reference

| Property | Description |
|---|---|
| `server.port` | Backend server port |
| `spring.datasource.url` | PostgreSQL JDBC URL |
| `spring.datasource.username` | Database username |
| `spring.datasource.password` | Database password |
| `ollama.base-url` | Ollama service URL |
| `ollama.model-name` | Main chat model |
| `ollama.tool-model-name` | Tool-calling model |
| `ollama.embedding.model` | Embedding model |
| `rag.chunk-size` | Document chunk size |
| `rag.chunk-overlap` | Chunk overlap |
| `rag.similarity-threshold` | Minimum retrieval similarity |

---

## 🔒 Security Considerations

Nex Forge incorporates several security mechanisms:

- JWT-based authentication.
- Refresh token rotation and revocation.
- Firebase ID token verification through Firebase Admin SDK.
- Spring Security request filtering.
- Authenticated user context.
- User-specific document ownership checks.
- PDF file type and size validation.
- Environment-based secret management.

Sensitive configuration, database credentials, JWT secrets, and Firebase service-account credentials must never be committed to source control.

---

## 🧪 Future Enhancements

The platform is designed to evolve into a more advanced AI developer ecosystem.

- [ ] Integrate LangGraph for advanced stateful AI workflows.
- [ ] Explore Spring AI for Spring-native model and provider integrations.
- [ ] Introduce multi-agent collaboration.
- [ ] Implement streaming AI responses.
- [ ] Improve RAG retrieval using hybrid search and reranking.
- [ ] Add OCR support for scanned PDF documents.
- [ ] Implement automated integration and unit testing.
- [ ] Add observability, monitoring, and distributed tracing.
- [ ] Improve production model-serving infrastructure.
- [ ] Add evaluation pipelines for measuring LLM response quality.

---

## 👨‍💻 Author

**Vedant Nigam**

- GitHub: [@vedantnigam0104](https://github.com/vedantnigam0104)

---

<p align="center">
  **Nex Forge — Building Intelligent Developer Experiences.**
</p>

<p align="center">
  ⭐ If you find this project interesting, consider giving the repository a star!
</p><img width="1920" height="1080" alt="Screenshot (270)" src="https://github.com/user-attachments/assets/c8dbbba3-9ba2-4067-a95f-c904faf13892" />
<img width="1920" height="1080" alt="Screenshot (269)" src="https://github.com/user-attachments/assets/9fdb8512-be38-46c9-9ced-54f6cf6f1582" />
<img width="1920" height="1080" alt="Screenshot (268)" src="https://github.com/user-attachments/assets/ac4cd635-844b-4c9f-8651-1f4ad6242f2d" />
<img width="1920" height="1080" alt="Screenshot (267)" src="https://github.com/user-attachments/assets/94232e70-b998-43c6-8e87-b9b057a25e85" />
