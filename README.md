# AI Support Demo

A ready-to-run demonstration of the **AppJars AI Support** framework — a full-stack, AI-powered
support chat you can drop into a Vaadin application. It runs entirely on your machine using a local
LLM (Ollama) and a vector database (PostgreSQL + pgvector), so you can try every feature without any
API key.

The demo opens on a public landing page that explains the features and offers **guided tours** of
each view, and it signs you in with a single click — no credentials to type.

Visit the official [AppJars documentation](https://docs.appjars.com) for more information. Features,
technical requirements and pricing are on the
[AI Support page of the AppJars catalog](https://www.appjars.com/catalog/ai-support/).

---

## What you get out of the box

When the application starts for the first time, a `DemoDataInitializer` creates all the demo data
automatically (and skips anything that already exists on later restarts):

| Entity | Value | Purpose |
|--------|-------|---------|
| **LLMs** | `llama3.2:3b` (Ollama) + **disabled OpenAI, Anthropic and Gemini placeholders** | The working local model, plus ready-to-fill hosted providers, each with the content types its model accepts |
| **Prompts** | `General Prompt`, `Support Prompt — Customer`, `Support Prompt — Internal` | Markdown system prompts, each seeded with **revision history** |
| **Categories** | `Product Knowledge Base`, `Internal Support Playbook` | Two separate knowledge bases |
| **Documents** | `Zephyr One Support Guide`, `Zephyr One Internal Playbook` | Fictional docs embedded as vectors for RAG |
| **Tools** | `MowerRegistryTools`, `RmaTools` | `@Tool` beans over a fictional mower registry and RMA desk |
| **Assistants** | `General Assistant` *(default)*, `Support Assistant`, `Support Assistant (Internal)` | Plain chat + two document-grounded assistants, each assigned its own tools |
| **Channels** | One WhatsApp, Facebook, Instagram and Web channel | Made-up credentials: they show how channels look, but reach no provider |
| **Conversations** | Six chats: support with a human takeover, general, a tool call, a voice note, one from WhatsApp and one from the website | Pre-built so the chat and LLM Inspector are populated on first run |

### Channels

The **Channels** view lists one channel of each built-in type, all answered by the Support
Assistant: WhatsApp, Facebook and Instagram (disabled), with made-up Meta identifiers and tokens, and
a Web channel for `https://www.lumen.example`. They show how channels are configured, but none is
connected: real ones need a Meta app (see the
[documentation](https://docs.appjars.com/ai-support/administrator-features/configure-meta-channels/)),
and a Web channel needs the embedded chat, which is disabled in `application.properties`. The seeded
WhatsApp conversation is closed, so nobody replies to it with the fake token.

### Assistants and knowledge bases: seeing RAG clearly

The demo ships three assistants on purpose:

- The **General Assistant** talks about anything, like any chatbot (no documents).
- The **Support Assistant** (customer-facing) and **Support Assistant (Internal)** (agent-facing) are
  each grounded on a **different** knowledge base about a **fictional** product — the *Zephyr One*
  robotic mower by *Lumen Robotics*. Because the product is made up, its facts (error codes, warranty
  terms, escalation rules…) exist **only** in the documents, so a correct answer proves it came from
  Retrieval-Augmented Generation (RAG), not model training. Ask both the same question (e.g. *"How do
  I handle error E-27?"*) and they answer differently, each from its own document.

The knowledge bases live at `src/main/resources/documents/zephyr-one-support.md` (customer) and
`zephyr-one-internal-playbook.md` (internal) — open them to see the facts each assistant can ground on.

### Tools: assigned per assistant

Two `@Tool` beans in `com.appjars.aisupport.demo.tools` (the package `appjars.aisupport.tooling.allowedPackages`
points at) work on fictional data, so you can see an assistant call your own code:

| Tool bean | Tools | Assigned to |
|---|---|---|
| `MowerRegistryTools` | `lookUpMower`, `checkWarranty`, `showDockWiringDiagram` (returns an image) | **Support Assistant**, as the whole class |
| `RmaTools` | `getRmaStatus`, `openRma` | **Support Assistant (Internal)**, as the whole class, plus the single `lookUpMower` tool |

The General Assistant has no tools. Open an assistant's **Tools** tab to see both kinds of
assignment: a whole class also covers the tools added to it later; a single tool covers just that
one. The registry knows the serial numbers `ZO-2207-0418` (Sophia's), `ZO-2311-1093` and
`ZO-2402-0077` (Leo's).

`showDockWiringDiagram` returns an image, which ai-support stores with the answer and sends only to
models that read images in tool results (OpenAI on the Responses API, Anthropic, Gemini). The local
Ollama model receives a note naming the image instead.

### Pre-seeded conversations

So the app is not empty on first run, six conversations are seeded (no LLM is called to produce
them — the messages are fixed):

- A **support chat** in **manual** mode: *Leo* (customer) asks the Support Assistant about error E-27,
  the assistant answers from the guide, and *Olivia* (admin) takes the conversation over, so the
  assistant stops answering it. She also leaves an **admin-only** internal note that **mentions**
  *Marcus*.
- A **general chat**: *Sophia* (customer) chats with the General Assistant.
- A **warranty chat**: Sophia gives the Support Assistant her serial number and it calls the
  `checkWarranty` tool before answering.
- A **voice note chat**: Leo asks about the dock warranty with a recorded **voice note**; its
  transcript shows under the audio, and it is what the text-only model read.
- A **WhatsApp chat**, already closed: a customer asks whether the Zephyr One handles a steep garden.
  The chat list shows active conversations by default; filter by the closed status to see it.
- A **website chat**: an anonymous visitor of the Web channel asks about charging times.

This shows the visibility model (admins see every conversation and the admin-only note; each customer
sees only their own), and it populates the **LLM Inspector** — open the support conversation there to
see the retrieved document chunk that grounded the answer, or the warranty conversation to see the
tools sent to the model and the call it made.

---

## Prerequisites

- **Java 21+**
- **Maven 3.8+**
- **Docker** and **Docker Compose**

---

## 1. Start the infrastructure

The `docker-compose.yaml` file starts three services:

- **`vectorial_db`** — PostgreSQL 18 with the `pgvector` extension (port `5432`)
- **`ollama`** — Ollama server (port `11434`)
- **`ollama-init`** — a one-shot container that pulls the `llama3.2:3b` model into Ollama, then exits

```bash
docker compose up -d
```

> The first run downloads the `llama3.2:3b` model (~2 GB). Wait for the `ollama-init` container to
> finish before starting the application:
>
> ```bash
> docker compose logs ollama-init --follow
> ```

---

## 2. Run the application

```bash
mvn
```

(`spring-boot:run` is the default goal.) Then open **http://localhost:8080**.

On first startup you will see log lines like:

```
INFO  DemoDataInitializer  - Created LLM 'llama3.2:3b'.
INFO  DemoDataInitializer  - Created disabled OpenAI placeholder LLM.
INFO  DemoDataInitializer  - Created disabled Anthropic placeholder LLM.
INFO  DemoDataInitializer  - Created prompt 'Support Prompt — Customer' with 3 revisions.
INFO  DemoDataInitializer  - Created category 'Internal Support Playbook'.
INFO  DemoDataInitializer  - Embedded document 'Zephyr One Support Guide'.
INFO  DemoDataInitializer  - Created assistant 'Support Assistant (Internal)'.
INFO  DemoDataInitializer  - Created channel 'Lumen WhatsApp'.
INFO  DemoConversationSeeder - Seeded demo conversations.
```

Embedding the document may take a moment while it is chunked and stored as vectors.

---

## Using the demo

### Guided tours

http://localhost:8080 opens on a public landing page (no login required) that summarizes the
features and carries a **Guided tour** menu, also available from the navbar once you are signed in.

Each tour highlights the real elements of a screen and explains them step by step, one popover at a
time. Ten tours are available:

| Tour | Covers |
|---|---|
| **This page** | What the demo contains, how to sign in, and free mode |
| **AI chat** | Conversation list, starting a chat, search and filter, writing and sending, choosing an assistant, automatic and manual mode, RAG, tools and voice notes |
| **Chat bubble** | The floating assistant: switching conversations, sending, moving and resizing it |
| **Assistants** | The assistant list, creating one, assigning tools, and what the default assistant does |
| **Prompts** | The prompt list, creating one, and what makes a good prompt alongside AI Support's fixed rules |
| **Language models** | The seeded models, adding an OpenAI, Anthropic, Gemini or Ollama provider with its content types, and the system LLM |
| **Documents** | The knowledge base, uploading a document, and connecting it to an assistant |
| **Categories** | Grouping documents and wiring them to assistants |
| **LLM Inspector** | Picking a conversation, the exchange breakdown (RAG chunks, tool calls, tokens), and digging into a message |
| **Channels** | The seeded channels, creating one, and connecting it to Meta or a website |

Starting a view tour while signed out takes you to the sign-in screen first; the tour is remembered
for the session and resumes by itself once you pick an account, so you can launch any tour straight
from the landing page. If you are already signed in it just navigates there.

Tours are driven by [Driver.js](https://driverjs.com). Leave a tour at any step with `Esc` or by
clicking outside the popover.

### Signing in

Click **Sign in** and pick any of the four demo accounts — no password needed:

| Account | Role | What it shows |
|---------|------|---------------|
| **Olivia** | Administrator | Support Lead — sees **every** customer conversation, can take one over from the assistant and post internal, admin-only notes |
| **Marcus** | Administrator | AI Manager — configures assistants and their tools, models, prompts, the knowledge base and channels |
| **Sophia** | Customer | Chats with support and the AI assistant; sees only her own conversations |
| **Leo** | Customer | A second customer identity, handy for trying a multi-user conversation |

Sign in as an administrator to see the whole picture, or as a customer to see the end-user
experience. Open the app in two browsers (e.g. Olivia and Sophia) to try a multi-user conversation.

### Chatting, and proving RAG

Start chatting from the **AI chat** view or the floating chat bubble. Use the assistant selector to
switch between the two assistants:

- With the **Support Assistant**, ask questions about the Zephyr One:
  - *"What does error code E-27 mean?"*
  - *"How long is the Zephyr One battery warranty?"*
  - *"What is Lumen Robotics' return policy?"*

  The answers come straight from the knowledge base. Now ask something that isn't in the guide and
  it will honestly tell you it doesn't have that information.

- With the **Support Assistant**, give a serial number to make it call a tool:
  - *"Is my Zephyr One ZO-2207-0418 still under warranty?"*
  - *"Show me how the boundary wire connects to the dock."*

  Then open the conversation in the **LLM Inspector** to see the tool call, its arguments and result.
  A small local model does not always decide to call a tool; the hosted providers do so reliably.

- With the **General Assistant**, ask anything — it behaves like a normal chatbot.

You can also attach files to a message (up to 3 per message, 10 MB each). Each LLM declares the
content types its model accepts, editable in its form: the local model reads text only, so a PDF
reaches it as its text and other files as a note naming them. Markdown, CSV and Excel files are
accepted too.

Voice notes can be recorded where the assistant's model hears audio or the **system LLM** transcribes
it. The local Ollama model does neither, so the recorder appears once you mark an OpenAI or Gemini
LLM as the system LLM.

### The admin panel

The navigation menu opens the management views: **Assistants**, **Prompts**, **Language models
(LLMs)**, **Categories**, **Documents**, the **LLM Inspector** (to see the exact prompt, retrieved
chunks, tool calls and token usage of each exchange) and **Channels** (WhatsApp / Facebook /
Instagram / Web).

---

## A note on response times

The default setup uses `llama3.2:3b` running locally via Ollama — a small model running on CPU, so
**responses can take from a few seconds to a few minutes** depending on your hardware.

If it is too slow, you have two options:

### Use a different Ollama model

```bash
docker exec ollama ollama pull llama3.1:8b
```

Then go to **LLMs**, edit the `llama3.2:3b` entry and update the `modelName` in its configuration.

### Use a hosted provider instead

For much faster, higher-quality responses, use one of the pre-seeded **OpenAI**, **Anthropic** or
**Gemini (add your key)** entries:

1. Go to **LLMs** and edit the entry — it starts *disabled*.
2. Enter your API key and a model name (e.g. `gpt-5-mini`), then enable it. Use **Test** to check the
   configuration before saving.
3. Go to **Assistants**, edit an assistant and switch its LLM to that entry.

The OpenAI entry uses the **Responses** API with reasoning effort `low`, which OpenAI's reasoning
models need to call tools. Clear the reasoning effort for a model that does not reason.

---

## Token estimation

A HuggingFace tokenizer for `llama3.2:3b` is bundled in the `tokenizers/` folder and pre-configured
in `application.properties`, so token estimation works out of the box:

```properties
appjars.aisupport.tokenizer.llama3=tokenizers/llama3-tokenizer.json
```

---

## Configuration

All configuration lives in `src/main/resources/application.properties`, organized into sections. It
lists **every** property the appjar supports, so you can see what is available at a glance —
properties the demo does not need are left with an empty value.
Every property is documented in the
[AI Support documentation](https://docs.appjars.com/ai-support/overview/):

| Section | What it configures |
|---|---|
| **Spring / Database** | Datasource URL, credentials and the Hibernate DDL strategy |
| **Vaadin** | Server push mode for the UI |
| **Database Connection** | Host, port and name of the PostgreSQL instance |
| **PgVector / Embedding Store** | Vector dimensions and the embeddings table name |
| **External Embedding Model** | Optional ONNX embedding model and tokenizer paths |
| **Retrieval (RAG)** | Chunks per query, similarity threshold and aggregation limits |
| **RAG Scoring Model** | Optional ONNX re-ranker used to score retrieved chunks |
| **Advanced RAG** | Search-query guidance file, queries generated per message and length limits |
| **Prompts and Moderation** | Assistant rules, summary and moderation guidance files, summary timing, moderation toggle and reply |
| **LLM Models and Tokenizers** | Request timeout, moderation model, Anthropic answer limit, Ollama context window, model catalog and tokenizer paths |
| **Transcription** | Whether audio is transcribed, and OpenAI's speech-to-text model |
| **Chat Messages** | Longest message and longest context a message carries |
| **Chat Attachments** | Storage directory and the per-message file count and size limits |
| **Chat Memory** | Token budgets of a session's memory, attachment and media estimates, and the summarizer |
| **Tooling** | Packages scanned for `@Tool`-annotated beans exposed to the LLM |
| **Channels** | WhatsApp / Facebook / Instagram toggles, webhook secrets and verify tokens |
| **Embedded Chat** | The `<ai-support-chat>` web component for other sites (disabled in the demo): hosts, visitor key, features, limits and purge |
| **Date and Time Formatting** | Date, time and datetime display patterns |
| **Scheduled Maintenance** | Schedules and rules for closing idle sessions and pruning old records |
| **View Routes** | URL paths for each view |

---

## Stopping the infrastructure

```bash
docker compose down
```

To also remove stored data (models, database):

```bash
docker compose down -v
```
