# Technical Documentation Structure

## Hierarchical Organization

Complete Framepost technical documentation organized by topic, use case, and dependency relationships.

---

## 📚 Level 1: Documentation Categories

### 1️⃣ **API Reference & Documentation** (Foundation)
**Purpose:** Complete API documentation for developers integrating with Framepost  
**Audience:** API Developers, Frontend Engineers  
**Dependency:** None (foundational)

#### Pages:
- **API Error Reference**
  - HTTP status codes (400, 401, 403, 404, 422, 429, 500, 502, 503)
  - Error response schema with examples
  - Retry strategies by error type
  - Rate limiting and backoff guidance
  - Provider-specific error codes (OpenAI, RunningHub)
  - [Confluence: 360495](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/360495)

- **API Code Examples**
  - cURL examples (8 scenarios)
  - JavaScript/TypeScript async patterns
  - Java OkHttp implementation
  - Response handling and error processing
  - File upload patterns
  - SSE subscription examples
  - [Confluence: 557160](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/557160)

- **Environment Variables Reference**
  - Backend configuration (OpenAI, MongoDB, R2, Sessions)
  - Frontend build variables
  - Security best practices
  - Development vs production setup
  - Validation checklist
  - [Confluence: 950273](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/950273)

#### Use Cases:
- Building API integrations
- Implementing error handling
- Setting up new environment
- Debugging failed requests
- Configuring deployments

---

### 2️⃣ **Data Models & Storage** (Foundation)
**Purpose:** Comprehensive data model and storage documentation  
**Audience:** Database Engineers, Backend Developers  
**Dependency:** None (foundational)

#### Pages:
- **MongoDB Database Schemas**
  - 8 collections with full documentation
    - `users` - User accounts
    - `pages` - User pages
    - `content_generations` - Generation records
    - `content_inputs` - Input files
    - `content_outputs` - Generated outputs
    - `conversations` - Chat conversations
    - `agent_events` - Event log
    - `instructions` - Custom instructions
  - Field schemas with types and validation
  - Indexing strategy for performance
  - Relationships and foreign keys
  - TTL policies for data retention
  - Query examples and best practices
  - [Confluence: 917505](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/917505)

- **Storage Lifecycle Diagram & Media Management**
  - Media storage lifecycle (11 phases)
  - R2 object key structure and naming conventions
  - Input/output handling patterns
  - StorageService implementation
  - Database schemas (content_inputs/outputs)
  - Cleanup and maintenance jobs
  - Monitoring metrics and alerts
  - [Confluence: 1212417](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1212417)

#### Use Cases:
- Designing database queries
- Optimizing storage access
- Implementing file upload
- Managing media lifecycles
- Performance tuning
- Data retention policies

---

### 3️⃣ **Architecture & System Design** (Diagrams)
**Purpose:** Visual representation of system flows and interactions  
**Audience:** Architects, Senior Developers, Tech Leads  
**Dependency:** Builds on (1) and (2)

#### Pages:
- **Request Flow Sequence Diagram**
  - Browser → Backend → Provider flow
  - 13-step complete request lifecycle
  - Authentication & authorization steps
  - Input validation layer
  - File upload handling
  - Provider adapter selection
  - R2 storage integration
  - Response streaming via SSE
  - Error handling paths
  - State transitions
  - Performance considerations
  - Security checkpoints
  - [Confluence: 196670](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/196670)

- **Agent Loop Execution Diagram**
  - Multi-turn conversation flow
  - OpenAI Responses API integration
  - Tool resolution and execution
  - Event persistence to MongoDB
  - Loop termination conditions
  - Tool handler implementation patterns
  - Error handling in tool execution
  - [Confluence: 1048577](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1048577)

#### Use Cases:
- Understanding request lifecycle
- Implementing new API endpoints
- Debugging request failures
- Building agent-based features
- Performance optimization
- System design reviews

---

### 4️⃣ **Performance, Scaling & Operations**
**Purpose:** Production optimization and scaling strategies  
**Audience:** Backend Engineers, DevOps, Site Reliability Engineers  
**Dependency:** Builds on (1), (2), (3)

#### Pages:
- **Performance & Scaling Guide**
  - System limits and timeouts reference
  - Concurrency limits (database, HTTP, API rates)
  - File and media limits
  - Database optimization strategies
    - Indexing strategy with examples
    - Query optimization patterns
    - Connection pooling configuration
  - R2 storage optimization
    - URL caching strategies
    - Multipart upload for large files
  - API response optimization
    - Pagination patterns
    - Lazy loading strategies
    - Response compression
  - Frontend optimization
    - Request batching
    - Image lazy loading
    - React performance tuning
  - Scaling considerations
    - Vertical scaling guide
    - Horizontal scaling patterns
    - Load balancing configuration
  - Monitoring & bottleneck identification
    - Key metrics to track
    - Identifying performance issues
    - Database profiling techniques
    - Memory leak detection
  - Performance testing with Apache JMeter
  - Recommended resource allocation by deployment size
  - Common performance issues & solutions
  - [Confluence: 1081345](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1081345)

#### Use Cases:
- Investigating slow endpoints
- Planning for growth
- Optimizing database queries
- Setting up monitoring
- Capacity planning
- Load testing before launch

---

### 5️⃣ **Security & Authentication**
**Purpose:** Security practices and access control implementation  
**Audience:** Security Engineers, Backend Developers, DevOps  
**Dependency:** Builds on (1) and (3)

#### Pages:
- **Security & Authentication Deep Dive**
  - Authentication architecture
    - Session token generation and validation
    - JWT implementation with HMAC-SHA256
    - Session middleware implementation
    - Token expiration and refresh
  - Authorization patterns
    - User ownership verification
    - Page-scoped access control
  - Credential management
    - Environment variable storage
    - API key rotation procedures
    - Secure credential handling
  - Input validation & sanitization
    - Prompt injection prevention
    - File upload validation with magic bytes
    - Type and size validation
  - CSRF protection
    - CookieCsrfTokenRepository configuration
    - Frontend token inclusion
  - CORS configuration
    - Domain whitelist setup
    - Credentials in CORS requests
  - Data privacy & access control
    - Conversation privacy levels
    - Media file access control
  - Secure logging & monitoring
    - What to log vs what NOT to log
    - Sensitive data handling
  - Security checklist for production
  - [Confluence: 1114113](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1114113)

#### Use Cases:
- Implementing authentication
- Securing API endpoints
- Managing credentials
- Rotating secrets
- Compliance audits
- Security reviews

---

### 6️⃣ **Deployment & Infrastructure**
**Purpose:** Deployment, containerization, and infrastructure as code  
**Audience:** DevOps Engineers, Site Reliability Engineers, Backend Leads  
**Dependency:** Builds on (1), (2), (4), (5)

#### Pages:
- **Deployment & Infrastructure Guide**
  - Local development setup
    - Backend (Java 21, Spring Boot)
    - Frontend (Node.js, React, Vite)
    - MongoDB local setup
    - R2 configuration
  - Docker & containerization
    - Dockerfile for backend (multi-stage)
    - Dockerfile for frontend
    - docker-compose.yml with health checks
  - Kubernetes deployment
    - ConfigMap for environment variables
    - Secret for sensitive data
    - Deployment manifests with health probes
    - Service configuration
    - Ingress for routing and TLS
    - Horizontal Pod Autoscaler (HPA)
  - CI/CD pipeline (GitHub Actions)
    - Test stage
    - Build stage (Docker image push)
    - Deploy stage (kubectl rollout)
  - Database migrations
    - MongoDB schema setup
    - Initial index creation
    - Migration procedures
  - Monitoring & logging
    - Prometheus metrics configuration
    - ELK stack (Elasticsearch, Logstash, Kibana)
  - Troubleshooting common deployment issues
  - Production checklist
  - [Confluence: 786445](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/786445)

#### Use Cases:
- Deploying to new environment
- Setting up Kubernetes cluster
- Configuring CI/CD pipeline
- Scaling to production
- Disaster recovery planning
- Blue-green deployments

---

### 7️⃣ **Development & Testing**
**Purpose:** Local development and testing strategies  
**Audience:** Developers (all levels), QA Engineers  
**Dependency:** Builds on (1), (2), (3)

#### Pages:
- **Testing & Debugging Guide**
  - API testing with cURL
    - Authentication & session tokens
    - Image generation workflow
    - Error scenario testing (400, 401, 403, 404, 422, 429, 500)
  - Database debugging
    - MongoDB query inspection
    - Performance monitoring
    - Index management
  - Frontend debugging
    - Browser console techniques
    - API request logging
    - Redux state inspection
    - Performance profiling
  - Backend debugging
    - Java logging configuration
    - Logging best practices
    - What NOT to log (security)
  - Mock provider testing
    - Stubbed OpenAI responses
    - Local testing without real API calls
  - Test scenario checklist
    - Authentication tests
    - Generation workflow tests
    - Error handling tests
    - Authorization tests
    - Data integrity tests
    - Performance tests
  - Troubleshooting common issues
  - [Confluence: 1146881](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1146881)

- **Tool Registration & Integration Guide**
  - ToolRegistry architecture overview
  - Creating custom tools (5-step walkthrough)
    - Define tool interface
    - Implement tool handler
    - Register in ToolRegistry
  - Tool definition schema
    - Input schema specification
    - Parameter types and validation
  - Error handling patterns
    - Try-catch-return pattern
    - Retry logic for transient failures
  - Built-in tools catalogue
    - Database query tool
    - File operations tool
    - Web search tool
    - API call tool
    - Image generation tool
  - Tool testing checklist
  - Integration example (search in chat)
  - Common pitfalls & solutions
  - [Confluence: 295301](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/295301)

#### Use Cases:
- Testing API endpoints locally
- Debugging backend issues
- Building custom tools
- Setting up mock providers
- Automated testing
- Integration testing

---

### 8️⃣ **Troubleshooting & Support**
**Purpose:** Issue diagnosis and resolution procedures  
**Audience:** Support Engineers, Backend Developers, DevOps  
**Dependency:** Builds on all categories (1-7)

#### Pages:
- **Troubleshooting & Common Issues**
  - API & HTTP issues
    - 401 Unauthorized (session expired)
    - 403 Forbidden (access denied)
    - 429 Too Many Requests (rate limit)
  - Database issues
    - MongoDB connection timeout
    - Slow queries (>100ms)
    - Database replication lag
  - Storage (R2) issues
    - R2 upload fails (403 Forbidden)
    - R2 download returns 404
  - Provider (OpenAI/RunningHub) issues
    - OpenAI rate limit (429)
    - RunningHub webhook not received
  - Performance issues
    - High memory usage (>80% heap)
    - Slow frontend (high latency)
  - Deployment issues
    - Pod crashes on Kubernetes
    - Configuration invalid
  - Critical monitoring alerts
  - [Confluence: 1179649](https://arunkumarreddy127.atlassian.net/wiki/spaces/~5e847622caa47a0c19961931/pages/1179649)

#### Use Cases:
- API returns unexpected error
- Database connection fails
- R2 upload errors
- Performance degradation
- Pod crashes in Kubernetes
- Production incidents

---

## 📊 Content Organization by Relationship

### Foundational (No Dependencies)
```
API Reference & Documentation
Data Models & Storage
```

### Architecture (Depends on Foundation)
```
Architecture & System Design
  ↑ Depends on: (1) API Reference, (2) Data Models
```

### Operations (Depends on Architecture + Foundation)
```
Performance, Scaling & Operations
Security & Authentication
Deployment & Infrastructure
  ↑ Depends on: (1), (2), (3), (4), (5)
```

### Support (Depends on All)
```
Development & Testing
Troubleshooting & Support
  ↑ Depends on: All previous categories
```

---

## 🎯 Content Map by Use Case

### New Developer Onboarding
1. **Environment Variables Reference** ← Start here
2. **Request Flow Diagram** ← Understand the system
3. **API Code Examples** ← Learn by doing
4. **Testing & Debugging Guide** ← Practice locally
5. **Tool Integration Guide** ← Build features

**Approximate time:** 2-3 days

### Database Optimization
1. **MongoDB Database Schemas** ← Understand data model
2. **Performance & Scaling Guide** (Indexing section) ← Learn optimization
3. **Troubleshooting Guide** (Database Issues) ← Diagnose problems
4. **Testing & Debugging Guide** (Database debugging) ← Debug queries

**Typical time:** 2-4 hours per issue

### Production Deployment
1. **Deployment & Infrastructure Guide** ← Plan infrastructure
2. **Environment Variables Reference** ← Configure deployment
3. **Security Deep Dive** ← Implement security controls
4. **Performance & Scaling Guide** (Monitoring section) ← Set up monitoring
5. **Troubleshooting Guide** ← Handle incidents

**Deployment time:** 1-2 days setup + ongoing

### Security Implementation
1. **Security Deep Dive** (Architecture) ← Design security model
2. **Security Deep Dive** (Implementation) ← Code security features
3. **Testing & Debugging Guide** (Security testing) ← Test security
4. **Deployment Guide** (Security checklist) ← Deploy securely
5. **Troubleshooting Guide** (Monitoring alerts) ← Monitor production

**Implementation time:** 1-2 weeks

### API Integration
1. **Request Flow Diagram** ← Understand flow
2. **API Code Examples** ← See working code
3. **API Error Reference** ← Handle errors
4. **Testing & Debugging Guide** (API testing) ← Test locally
5. **Troubleshooting Guide** (API issues) ← Debug issues

**Integration time:** 2-4 hours

---

## 🔄 Cross-References Between Pages

### Within API Reference
- Error Reference → Code Examples (see working error handling)
- Code Examples → Environment Variables (see configuration)
- Environment Variables → Security Deep Dive (see credential management)

### Within Data & Storage
- MongoDB Schemas → Storage Lifecycle (see how data flows)
- Storage Lifecycle → Performance Guide (see optimization)
- Storage Lifecycle → Troubleshooting (see common storage issues)

### Within Architecture
- Request Flow → Agent Loop (similar structure)
- Both diagrams → Code Examples (implementation in code)

### Within Operations
- Performance Guide → Deployment Guide (see monitoring setup)
- Performance Guide → Troubleshooting (see bottleneck identification)
- Deployment Guide → Troubleshooting (see pod crash resolution)

### Within Security
- Security Deep Dive → API Error Reference (see 401/403 handling)
- Security Deep Dive → Environment Variables (see credential handling)

### Cross-Category
- Request Flow → MongoDB Schemas (see what data is stored)
- Agent Loop → Tool Integration (see how tools are executed)
- Performance Guide → Troubleshooting (see issue diagnosis)
- Deployment Guide → Troubleshooting (see troubleshooting by deployment type)

---

## 📈 Documentation Statistics

| Category | Pages | Topics | Code Examples | Diagrams |
|----------|-------|--------|----------------|----------|
| API Reference | 3 | 15+ | 50+ | 0 |
| Data & Storage | 2 | 12+ | 20+ | 1 |
| Architecture | 2 | 10+ | 5+ | 2 |
| Performance | 1 | 20+ | 15+ | 0 |
| Security | 1 | 10+ | 10+ | 0 |
| Deployment | 1 | 25+ | 20+ | 0 |
| Development | 2 | 15+ | 30+ | 0 |
| Troubleshooting | 1 | 20+ | 10+ | 0 |
| **TOTAL** | **13** | **127+** | **160+** | **3** |

---

## 🗂️ Confluence Space Structure

```
Project Onboarding Documentation (753700)
├── Technical Documentation Index (589972) ← START HERE
│
├── 1️⃣ API Reference & Documentation
│   ├── API Error Reference (360495)
│   ├── API Code Examples (557160)
│   └── Environment Variables Reference (950273)
│
├── 2️⃣ Data Models & Storage
│   ├── MongoDB Database Schemas (917505)
│   └── Storage Lifecycle Diagram (1212417)
│
├── 3️⃣ Architecture & System Design
│   ├── Request Flow Sequence Diagram (196670)
│   └── Agent Loop Execution Diagram (1048577)
│
├── 4️⃣ Performance, Scaling & Operations
│   └── Performance & Scaling Guide (1081345)
│
├── 5️⃣ Security & Authentication
│   └── Security & Authentication Deep Dive (1114113)
│
├── 6️⃣ Deployment & Infrastructure
│   └── Deployment & Infrastructure Guide (786445)
│
├── 7️⃣ Development & Testing
│   ├── Testing & Debugging Guide (1146881)
│   └── Tool Registration & Integration (295301)
│
└── 8️⃣ Troubleshooting & Support
    └── Troubleshooting & Common Issues (1179649)
```

---

## 🎓 Learning Paths

### Path 1: Backend Developer (1-2 weeks)
1. Environment Variables Reference
2. Request Flow Diagram
3. MongoDB Database Schemas
4. API Code Examples
5. Testing & Debugging Guide
6. Performance & Scaling Guide (selective)
7. Tool Integration Guide (if building tools)

### Path 2: Frontend Developer (3-4 days)
1. Environment Variables Reference
2. Request Flow Diagram (focus on steps 1-2, 14)
3. API Code Examples (TypeScript section)
4. Testing & Debugging Guide (cURL scenarios)
5. API Error Reference (error handling)

### Path 3: DevOps Engineer (3-5 days)
1. Deployment & Infrastructure Guide
2. Environment Variables Reference
3. Performance & Scaling Guide (Monitoring section)
4. Security Deep Dive (credential management)
5. Troubleshooting Guide (pod/deployment issues)

### Path 4: Security Engineer (1 week)
1. Security & Authentication Deep Dive
2. Environment Variables Reference (credential management)
3. API Error Reference (401, 403, rate limiting)
4. Deployment Guide (security checklist)
5. Troubleshooting Guide (security-related issues)

---

## 📝 Maintenance & Updates

**Review Cycle:** Quarterly  
**Update Triggers:**
- Major feature additions
- Security findings
- Performance optimization discoveries
- Deployment platform changes
- API changes

**Last Updated:** 2026-12-10  
**Version:** 1.0 (Complete Foundation)  
**Status:** ✅ All 13 pages published
