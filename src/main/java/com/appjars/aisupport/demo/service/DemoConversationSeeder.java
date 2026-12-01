/*-
 * #%L
 * AI Support - Demo
 * %%
 * Copyright (C) 2023 - 2026 Flowing Code
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */
package com.appjars.aisupport.demo.service;

import com.appjars.aisupport.business.service.LlmExchangeService;
import com.appjars.aisupport.business.service.MessageService;
import com.appjars.aisupport.business.service.ParticipantService;
import com.appjars.aisupport.business.service.SessionService;
import com.appjars.aisupport.business.service.MessageAttachmentService;
import com.appjars.aisupport.common.ContentStoreType;
import com.appjars.aisupport.common.ContentType;
import com.appjars.aisupport.common.SessionStatus;
import com.appjars.aisupport.common.SessionType;
import com.appjars.aisupport.model.AssistantDto;
import com.appjars.aisupport.demo.tools.MowerRegistryTools;
import com.appjars.aisupport.flow.util.AttachmentPathResolver;
import com.appjars.aisupport.flow.util.MentionText;
import com.appjars.aisupport.model.LlmExchangeDto;
import com.appjars.aisupport.model.MessageAttachmentDto;
import com.appjars.aisupport.model.MessageDto;
import com.appjars.aisupport.model.ParticipantDto;
import com.appjars.aisupport.model.SenderType;
import com.appjars.aisupport.model.SessionDto;
import com.appjars.aisupport.model.integrations.channel.ChannelDto;
import com.appjars.aisupport.model.util.EmbeddingChunk;
import com.appjars.aisupport.model.util.OfferedTool;
import com.appjars.aisupport.model.util.ToolCall;
import com.appjars.service.HasLogger;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.agent.tool.ToolSpecifications;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Comparator;
import java.util.function.Consumer;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Seeds pre-built conversations so the demo is not empty on first run and so the chat visibility
 * model and the LLM Inspector have something to show. Nothing here calls an LLM — every message and
 * exchange is hardcoded, written the way ai-support records real ones.
 *
 * <ul>
 * <li><b>Support conversation</b> (manual mode) — customer <b>Leo</b> asks the customer Support
 * Assistant about error E-27; the assistant answers (grounded on the Zephyr One guide), admin
 * <b>Olivia</b> takes the session over with a public follow-up, then leaves an <b>admin-only</b>
 * internal note that mentions <b>Marcus</b>. A matching {@link LlmExchangeDto} carries the retrieved
 * document chunk, so the Inspector shows RAG was used.</li>
 * <li><b>General conversation</b> — customer <b>Sophia</b> chats with the General Assistant (no
 * documents), backed by a non-RAG exchange for contrast in the Inspector.</li>
 * <li><b>Warranty conversation</b> — Sophia gives the Support Assistant her serial number and it
 * calls the {@code checkWarranty} tool; the exchange records the tools offered and the call made, so
 * the Inspector shows the tool tree.</li>
 * <li><b>Voice note conversation</b> — Leo asks the Support Assistant a question with a recorded
 * voice note; its stored transcript is shown under the audio and is what the text-only model
 * read.</li>
 * <li><b>WhatsApp conversation</b> (closed) — a customer writing from WhatsApp, answered by the
 * Support Assistant. It is closed, so nobody replies to it: the channel's credentials are made up
 * and a reply would fail to reach Meta.</li>
 * <li><b>Website conversation</b> — an anonymous visitor of the Web channel, named the way the
 * embedded chat names them.</li>
 * </ul>
 *
 * Result: admins see every conversation (and the admin-only note); each customer sees only their
 * own, without the note.
 */
@Component
@RequiredArgsConstructor
public class DemoConversationSeeder implements HasLogger {

    private static final String CUSTOMER = "Leo";
    private static final String ADMIN = "Olivia";
    private static final String GENERAL_CUSTOMER = "Sophia";
    private static final String AI_MANAGER = "Marcus";

    private static final String SOPHIA_SERIAL = "ZO-2207-0418";

    // A WhatsApp user is named after their profile and identified by their phone number.
    private static final String WHATSAPP_CUSTOMER = "Daniel Brooks";
    private static final String WHATSAPP_CUSTOMER_PHONE = "15550147731";
    private static final String WEB_VISITOR = "visitor-3f9a2c";

    private static final String VOICE_NOTE_RESOURCE = "attachments/voice-note-dock-warranty.m4a";
    private static final String VOICE_NOTE_FILENAME = "voice-note-dock-warranty.m4a";
    private static final String VOICE_NOTE_TRANSCRIPT = "Hi, it's Leo again. Quick question: how long "
        + "is the warranty on the HomeBase Z charging dock? Mine is about a year and a half old, and "
        + "the charging light keeps blinking.";
    // Prefix ai-support puts before the transcript of audio sent to a model that does not hear it.
    private static final String TRANSCRIPT_NOTE =
        "[This model does not hear audio, so the transcript of this audio is included.]\n\n";

    // The rules ai-support puts before every assistant prompt, from the default rules-file.
    private static final String ASSISTANT_RULES_RESOURCE = "prompts/defaults/assistant-rules.md";

    private final SessionService sessionService;
    private final MessageService messageService;
    private final ParticipantService participantService;
    private final LlmExchangeService llmExchangeService;
    private final MessageAttachmentService attachmentService;
    private final AttachmentPathResolver attachmentPaths;
    private final MowerRegistryTools mowerRegistryTools;

    /** Seeds the demo conversations once, only if no session exists yet (so restarts are safe). */
    public void seed(AssistantDto generalAssistant, AssistantDto customerSupportAssistant,
        ChannelDto whatsappChannel, ChannelDto webChannel) {
        if (!sessionService.findAll().isEmpty()) {
            return;
        }
        seedSupportConversation(customerSupportAssistant);
        seedGeneralConversation(generalAssistant);
        seedWarrantyConversation(customerSupportAssistant);
        seedVoiceNoteConversation(customerSupportAssistant);
        seedWhatsappConversation(customerSupportAssistant, whatsappChannel);
        seedWebConversation(customerSupportAssistant, webChannel);
        logger().info("Seeded demo conversations.");
    }

    private void seedSupportConversation(AssistantDto assistant) {
        Instant start = Instant.now().minus(Duration.ofHours(2)).truncatedTo(ChronoUnit.MILLIS);

        // Manual mode: Olivia took the session over, so the assistant no longer answers it.
        SessionDto session = createSession(CUSTOMER, "Zephyr One error E-27 — mower stopped mid-mow",
            assistant, SessionType.MANUAL);
        participantService.saveAll(List.of(
            participant(session, CUSTOMER, false, false, start.minusSeconds(60)),
            participant(session, ADMIN, false, true, start.minusSeconds(60)),
            participant(session, AI_MANAGER, false, true, start.plusSeconds(360)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        MessageDto question = save(message(session, CUSTOMER, SenderType.USER, start,
            "My Zephyr One stopped mid-mow and shows **error E-27**. What does that mean and what should I do?")
                .processed(true).build());

        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(5),
            """
                Sorry to hear that! **Error E-27** means the **boundary wire is disconnected**.

                Please check the boundary-wire connectors at the **HomeBase Z** dock and make sure they are \
                seated firmly, then press **Start** — the Zephyr One should resume. If E-27 keeps coming \
                back, contact Lumen Robotics support; this may be covered under your warranty.""")
                .processed(true).build());
        linkExchange(question, answer, supportExchange(session, question, answer, assistant));

        save(message(session, ADMIN, SenderType.ADMINISTRATOR, start.plusSeconds(300),
            """
                Hi Leo, Olivia from Lumen Robotics support here 👋. I've checked your details and you're \
                covered under warranty — I'm shipping a replacement connector today at no cost. You'll get \
                a tracking link by email shortly.""")
                .build());

        // Admin-only internal note: visible to admins, hidden from Leo. Mirrors the internal playbook,
        // and mentions Marcus the way the chat input stores a mention.
        MentionText.Result note = MentionText.parse("Internal: recurring E-27 points to a B12 boundary "
            + "module. Opened RMA-2231, shipping connector kit CK-27, logged a €40 goodwill credit. "
            + "@" + AI_MANAGER + " third B12 case this week, can the internal assistant flag them?",
            List.of(AI_MANAGER));
        save(message(session, ADMIN, SenderType.ADMINISTRATOR, start.plusSeconds(360), note.content())
            .mentions(note.usernames())
            .adminOnly(true).build());
    }

    private void seedGeneralConversation(AssistantDto assistant) {
        Instant start = Instant.now().minus(Duration.ofHours(1)).truncatedTo(ChronoUnit.MILLIS);

        SessionDto session = createSession(GENERAL_CUSTOMER, "Drafting a friendly out-of-office email",
            assistant, SessionType.AUTOMATIC);
        participantService.saveAll(List.of(
            participant(session, GENERAL_CUSTOMER, false, false, start.minusSeconds(60)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        MessageDto question = save(message(session, GENERAL_CUSTOMER, SenderType.USER, start,
            "Can you help me write a short, friendly out-of-office email for next week?")
                .processed(true).build());

        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(4),
            """
                Of course! Here's a short, friendly draft:

                > **Subject:** Out of office
                >
                > Hi, thanks for your message! I'm out of the office until Monday with limited access to \
                email. I'll reply as soon as I'm back. For anything urgent, please contact my colleague.

                Want me to adjust the tone or the dates?""")
                .processed(true).build());
        linkExchange(question, answer, generalExchange(session, question, answer, assistant));
    }

    private void seedWarrantyConversation(AssistantDto assistant) {
        Instant start = Instant.now().minus(Duration.ofMinutes(40)).truncatedTo(ChronoUnit.MILLIS);

        SessionDto session = createSession(GENERAL_CUSTOMER,
            "Battery warranty check for Zephyr One " + SOPHIA_SERIAL, assistant, SessionType.AUTOMATIC);
        participantService.saveAll(List.of(
            participant(session, GENERAL_CUSTOMER, false, false, start.minusSeconds(60)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        MessageDto question = save(message(session, GENERAL_CUSTOMER, SenderType.USER, start,
            "My Zephyr One (serial " + SOPHIA_SERIAL + ") only mows about 30 minutes before it shows "
                + "**E-40**. Is the battery still under warranty?")
                .processed(true).build());

        // The tool really runs, so the recorded result matches what the assistant would get today.
        String toolResult = mowerRegistryTools.checkWarranty(SOPHIA_SERIAL);
        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(7),
            """
                Hi Sophia! I checked your mower **%s**:

                %s

                **E-40** means low battery, and running only ~30 minutes instead of the usual 90 points to \
                the battery itself. As long as your **PowerCell L2** shows as covered above, the battery is \
                replaced under warranty — please contact Lumen Robotics support with your serial number to \
                start the claim.""".formatted(SOPHIA_SERIAL, toolResult.lines().skip(1)
                    .map(line -> "- " + line).reduce((a, b) -> a + "\n" + b).orElse("")))
                .processed(true).build());
        linkExchange(question, answer,
            warrantyExchange(session, question, answer, assistant, toolResult));
    }

    private void seedVoiceNoteConversation(AssistantDto assistant) {
        Instant start = Instant.now().minus(Duration.ofMinutes(20)).truncatedTo(ChronoUnit.MILLIS);

        SessionDto session = createSession(CUSTOMER, "HomeBase Z dock warranty (voice note)",
            assistant, SessionType.AUTOMATIC);
        participantService.saveAll(List.of(
            participant(session, CUSTOMER, false, false, start.minusSeconds(60)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        // A voice note is a message without text whose audio attachment carries the transcript.
        MessageDto question = save(message(session, CUSTOMER, SenderType.USER, start, "")
            .contentTokenCount(estimateTokens(VOICE_NOTE_TRANSCRIPT))
            .processed(true).build());
        attachVoiceNote(session, question);

        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(6),
            """
                Hi Leo! The **HomeBase Z charging dock** has a **24-month** warranty from the date of \
                purchase, so at about a year and a half old yours is still covered.

                A blinking charging light usually means the mower is not seated on the charging contacts: \
                clean them and check the dock stands on level ground. If it keeps blinking, contact Lumen \
                Robotics support for a warranty replacement.""")
                .processed(true).build());
        linkExchange(question, answer, voiceNoteExchange(session, question, answer, assistant));
    }

    private void seedWhatsappConversation(AssistantDto assistant, ChannelDto channel) {
        Instant start = Instant.now().minus(Duration.ofDays(1)).truncatedTo(ChronoUnit.MILLIS);

        SessionDto session = createSession(WHATSAPP_CUSTOMER, "Zephyr One on a 30% slope (WhatsApp)",
            assistant, SessionType.AUTOMATIC, s -> {
                s.setChannel(channel);
                s.setExternalId(WHATSAPP_CUSTOMER_PHONE);
            });
        participantService.saveAll(List.of(
            participant(session, WHATSAPP_CUSTOMER, false, false, start.minusSeconds(60)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        MessageDto question = save(message(session, WHATSAPP_CUSTOMER, SenderType.EXTERNAL, start,
            "Hi! My garden has a slope of about 30%. Can the Zephyr One handle it?")
                .processed(true).build());
        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(6),
            "Hi Daniel! Yes — the Zephyr One handles slopes of up to **35%**, so a 30% slope is fine. "
                + "Keep in mind that running it on steeper slopes is not covered by the warranty.")
                .processed(true).build());
        linkExchange(question, answer, ragExchange(session, question, "External", answer, assistant,
            "Zephyr One maximum slope", "chunk-zephyr-slope", "2",
            "Maximum slope | 35%", 6, "2. Specifications"));
        save(message(session, WHATSAPP_CUSTOMER, SenderType.EXTERNAL, start.plusSeconds(60),
            "Great, thanks! 👍").processed(true).build());
        sessionService.close(session);
    }

    private void seedWebConversation(AssistantDto assistant, ChannelDto channel) {
        Instant start = Instant.now().minus(Duration.ofMinutes(10)).truncatedTo(ChronoUnit.MILLIS);

        SessionDto session = createSession(WEB_VISITOR, "Charging time of the Zephyr One (website)",
            assistant, SessionType.AUTOMATIC, s -> s.setChannel(channel));
        participantService.saveAll(List.of(
            participant(session, WEB_VISITOR, false, false, start.minusSeconds(60)),
            participant(session, assistant.getName(), true, true, start.minusSeconds(60))));

        MessageDto question = save(message(session, WEB_VISITOR, SenderType.USER, start,
            "How long does the Zephyr One take to charge, and how long does it mow per charge?")
                .processed(true).build());
        MessageDto answer = save(message(session, assistant.getName(), SenderType.AUTOMATIC,
            start.plusSeconds(5),
            "A full charge on the **HomeBase Z** dock takes about **65 minutes**, and the Zephyr One "
                + "mows for about **90 minutes** per charge. It returns to the dock by itself when the "
                + "battery runs low.")
                .processed(true).build());
        linkExchange(question, answer, ragExchange(session, question, "User", answer, assistant,
            "Zephyr One charging and mowing time", "chunk-zephyr-charging", "2",
            "Typical mowing time per charge | 90 minutes\nTypical charging time | 65 minutes", 14,
            "2. Specifications"));
    }

    /**
     * Copies the bundled recording to where ai-support keeps the attachments of that message, and
     * stores it with its transcript, as if the system LLM had already transcribed it.
     */
    private void attachVoiceNote(SessionDto session, MessageDto message) {
        try (InputStream in = new ClassPathResource(VOICE_NOTE_RESOURCE).getInputStream()) {
            Path target = attachmentPaths.resolve(session.getId(), message.getId(), VOICE_NOTE_FILENAME);
            Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            MessageAttachmentDto attachment = MessageAttachmentDto.builder()
                .message(message)
                .type(ContentType.AUDIO)
                .filename(VOICE_NOTE_FILENAME)
                .mimeType("audio/mp4")
                .contentStoreType(ContentStoreType.URI)
                .textContent(target.toUri().toString())
                .kbSize((int) Math.ceil(Files.size(target) / 1024.0))
                .transcript(VOICE_NOTE_TRANSCRIPT)
                .build();
            attachment.setId(attachmentService.save(attachment));
        } catch (IOException e) {
            logger().error("Could not attach the demo voice note.", e);
        }
    }

    /**
     * Persists the exchange and wires it up the way the LLM Inspector expects: the exchange's
     * messageId and the assistant answer's exchangeId both reference the answer, and the question
     * points at its answer, so the whole turn (question, prompt, LLM, RAG chunks) shows in the tree.
     */
    private void linkExchange(MessageDto question, MessageDto answer, LlmExchangeDto exchange) {
        Long exchangeId = llmExchangeService.save(exchange);
        answer.setExchangeId(exchangeId);
        save(answer);
        question.setAnsweredBy(answer);
        save(question);
    }

    // --- builders --------------------------------------------------------------------------------

    private SessionDto createSession(String owner, String summary, AssistantDto assistant,
        SessionType type) {
        return createSession(owner, summary, assistant, type, session -> {
        });
    }

    /** Creates a session after {@code customize} sets what a channel session adds, such as its channel. */
    private SessionDto createSession(String owner, String summary, AssistantDto assistant,
        SessionType type, Consumer<SessionDto> customize) {
        SessionDto session = SessionDto.builder()
            .userId(owner)
            .summary(summary)
            .type(type)
            .status(SessionStatus.ACTIVE)
            .assistant(assistant)
            .build();
        customize.accept(session);
        session.setId(sessionService.createSession(session));
        return session;
    }

    private ParticipantDto participant(SessionDto session, String userId, boolean isAssistant,
        boolean isAdmin, Instant joinDate) {
        return ParticipantDto.builder()
            .session(session)
            .userId(userId)
            .isAssistant(isAssistant)
            .isAdmin(isAdmin)
            .isActive(true)
            .joinDate(joinDate)
            // The participant converter dereferences lastAssistantSeen without a null check, so set it
            // to the session's assistant.
            .lastAssistantSeen(session.getAssistant())
            .build();
    }

    private MessageDto.MessageDtoBuilder message(SessionDto session, String userId,
        SenderType senderType, Instant eventDate, String content) {
        return MessageDto.builder()
            .session(session)
            .userId(userId)
            .senderType(senderType)
            .eventDate(eventDate)
            .content(content)
            // Seed a token count so the LLM Inspector shows a value instead of "Unknown".
            .contentTokenCount(estimateTokens(content));
    }

    /** Rough token estimate (~4 characters per token) for the seeded messages. */
    private int estimateTokens(String content) {
        return Math.max(1, content.length() / 4);
    }

    private MessageDto save(MessageDto message) {
        message.setId(messageService.save(message));
        return message;
    }

    /** A RAG exchange whose retrieved chunk quotes the customer Zephyr One guide (shows RAG usage). */
    private LlmExchangeDto supportExchange(SessionDto session, MessageDto question,
        MessageDto answer, AssistantDto a) {
        String query = "Zephyr One error E-27 meaning and fix";
        EmbeddingChunk chunk = new EmbeddingChunk(
            "chunk-zephyr-e27", 0.86, "6", "zephyr-one-support", "Zephyr One Support Guide", null,
            null, "Product Knowledge Base",
            "E-27 — Boundary wire disconnected. Recommended action: check the boundary-wire connectors " + "at the HomeBase Z dock.",
            38, false, Map.of(query, 0.86), Map.of("section", "6. Error codes"));

        return baseExchange(session, answer, a)
            .promptTokenCount(90)
            .inputTokenCount(610)
            .outputTokenCount(150)
            .request(request(a, userMessage(question, "User", question.getContent())))
            .response(aiMessage(answer.getContent()))
            .offeredTools(offeredTools(MowerRegistryTools.class, 1))
            .toolCalls(List.of())
            .modelCallCount(1)
            .ragQueries(List.of(query))
            .ragRequestContent(query)
            .ragInputTokenCount(18)
            .ragOutputTokenCount(0)
            .ragTimeMs(320L)
            .embeddingChunks(List.of(chunk))
            .build();
    }

    /** A single-call RAG exchange whose one retrieved chunk quotes the customer guide. */
    private LlmExchangeDto ragExchange(SessionDto session, MessageDto question, String role,
        MessageDto answer, AssistantDto a, String query, String chunkId, String chunkIndex,
        String chunkText, int chunkTokens, String section) {
        return baseExchange(session, answer, a)
            .promptTokenCount(120)
            .inputTokenCount(640)
            .outputTokenCount(estimateTokens(answer.getContent()))
            .request(request(a, userMessage(question, role, question.getContent())))
            .response(aiMessage(answer.getContent()))
            .offeredTools(offeredTools(MowerRegistryTools.class, 1))
            .toolCalls(List.of())
            .modelCallCount(1)
            .ragQueries(List.of(query))
            .ragRequestContent(query)
            .ragInputTokenCount(estimateTokens(query))
            .ragOutputTokenCount(0)
            .ragTimeMs(280L)
            .embeddingChunks(List.of(new EmbeddingChunk(
                chunkId, 0.84, chunkIndex, "zephyr-one-support", "Zephyr One Support Guide", null,
                null, "Product Knowledge Base", chunkText, chunkTokens, false, Map.of(query, 0.84),
                Map.of("section", section))))
            .build();
    }

    /** A plain (non-RAG) exchange for the general assistant — no retrieved chunks, for contrast. */
    private LlmExchangeDto generalExchange(SessionDto session, MessageDto question,
        MessageDto answer, AssistantDto a) {
        return baseExchange(session, answer, a)
            .promptTokenCount(40)
            .inputTokenCount(240)
            .outputTokenCount(80)
            .request(request(a, userMessage(question, "User", question.getContent())))
            .response(aiMessage(answer.getContent()))
            .offeredTools(List.of())
            .toolCalls(List.of())
            .modelCallCount(1)
            .build();
    }

    /**
     * A tool exchange: the model asked for {@code checkWarranty}, got its result and answered on a
     * second call. The request is that last call, as ai-support records it.
     */
    private LlmExchangeDto warrantyExchange(SessionDto session, MessageDto question,
        MessageDto answer, AssistantDto a, String toolResult) {
        List<OfferedTool> offered = offeredTools(MowerRegistryTools.class, 2);
        String arguments = "{\"serialNumber\":\"" + SOPHIA_SERIAL + "\"}";
        int resultTokens = estimateTokens(toolResult);
        ToolCall call = new ToolCall(1, "checkWarranty", arguments, toolResult, false, 14L,
            resultTokens, estimateTokens(arguments) + 8, false);
        int definitionTokens = offered.stream().mapToInt(OfferedTool::inputTokenCount).sum();

        return baseExchange(session, answer, a)
            .promptTokenCount(120)
            .inputTokenCount(1480)
            .outputTokenCount(190)
            .request(request(a, userMessage(question, "User", question.getContent()),
                "{\"@type\":\"AiMessage\",\"text\":null}",
                "{\"@type\":\"ToolExecutionResultMessage\",\"text\":" + jsonString(toolResult) + "}"))
            .response(aiMessage(answer.getContent()))
            .offeredTools(offered)
            .toolCalls(List.of(call))
            .toolInputTokenCount(definitionTokens + resultTokens)
            .toolOutputTokenCount(call.outputTokenCount())
            .modelCallCount(2)
            .unavailableToolNames(List.of())
            .ragQueries(List.of("Zephyr One battery warranty E-40"))
            .ragRequestContent("Zephyr One battery warranty E-40")
            .ragInputTokenCount(12)
            .ragOutputTokenCount(0)
            .ragTimeMs(290L)
            .embeddingChunks(List.of(new EmbeddingChunk(
                "chunk-zephyr-warranty", 0.83, "3", "zephyr-one-support", "Zephyr One Support Guide",
                null, null, "Product Knowledge Base",
                "Lumen PowerCell L2 battery: 5 years (60 months). The warranty covers manufacturing "
                    + "defects only.",
                24, false, Map.of("Zephyr One battery warranty E-40", 0.83),
                Map.of("section", "3. Warranty"))))
            .build();
    }

    /** The voice note reached the text-only model as its transcript. */
    private LlmExchangeDto voiceNoteExchange(SessionDto session, MessageDto question,
        MessageDto answer, AssistantDto a) {
        String query = "HomeBase Z charging dock warranty";
        return baseExchange(session, answer, a)
            .promptTokenCount(120)
            .inputTokenCount(700)
            .outputTokenCount(110)
            .request(request(a,
                userMessage(question, "User", TRANSCRIPT_NOTE + VOICE_NOTE_TRANSCRIPT)))
            .response(aiMessage(answer.getContent()))
            .offeredTools(offeredTools(MowerRegistryTools.class, 1))
            .toolCalls(List.of())
            .modelCallCount(1)
            .ragQueries(List.of(query))
            .ragRequestContent(query)
            .ragInputTokenCount(9)
            .ragOutputTokenCount(0)
            .ragTimeMs(270L)
            .embeddingChunks(List.of(new EmbeddingChunk(
                "chunk-zephyr-dock-warranty", 0.88, "3", "zephyr-one-support",
                "Zephyr One Support Guide", null, null, "Product Knowledge Base",
                "HomeBase Z charging dock: 24 months.", 9, false, Map.of(query, 0.88),
                Map.of("section", "3. Warranty"))))
            .build();
    }

    // --- request payloads --------------------------------------------------------------------------

    /**
     * The messages of a model call as ai-support records them: the system message (its fixed rules,
     * then the assistant's prompt), the user message, and whatever follows it in a tool loop.
     */
    private String request(AssistantDto a, String... messages) {
        String instructions = "# Rules\n\n" + assistantRules() + "\n# Assistant instructions\n\n"
            + (a.getPrompt() != null ? a.getPrompt().getContent() : "");
        return "[{\"@type\":\"SystemMessage\",\"text\":" + jsonString(instructions) + "},"
            + String.join(",", messages) + "]";
    }

    /** A user message with the metadata ai-support sends with each message. */
    private String userMessage(MessageDto message, String role, String content) {
        String text = """
            # Messages

            ## Message

            - **Id:** %d
            - **Sender:** %s
            - **Role:** %s
            - **Sender type:** %s
            - **Date:** %s
            - **Visible to:** everybody

            ### Content

            %s
            """.formatted(message.getId(), message.getUserId(), role, message.getSenderType(),
            message.getEventDate(), content);
        return "{\"@type\":\"UserMessage\",\"text\":" + jsonString(text) + "}";
    }

    private String aiMessage(String text) {
        return "{\"@type\":\"AiMessage\",\"text\":" + jsonString(text) + "}";
    }

    private String assistantRules() {
        try (InputStream in = new ClassPathResource(ASSISTANT_RULES_RESOURCE).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            return "";
        }
    }

    /**
     * The definitions of a tool class as they were sent to the model, derived from the class itself
     * so they stay in step with it. Every demo tool parameter is a string.
     */
    private List<OfferedTool> offeredTools(Class<?> toolClass, int modelCalls) {
        return ToolSpecifications.toolSpecificationsFrom(toolClass).stream()
            .sorted(Comparator.comparing(ToolSpecification::name))
            .map(spec -> {
                JsonObjectSchema parameters = spec.parameters();
                String properties = parameters == null ? "" : parameters.properties().entrySet()
                    .stream()
                    .map(p -> jsonString(p.getKey()) + ":{\"type\":\"string\",\"description\":"
                        + jsonString(p.getValue().description()) + "}")
                    .reduce((x, y) -> x + "," + y).orElse("");
                String required = parameters == null || parameters.required() == null ? "" :
                    parameters.required().stream().map(this::jsonString)
                        .reduce((x, y) -> x + "," + y).orElse("");
                String json = "{\"name\":" + jsonString(spec.name()) + ",\"description\":"
                    + jsonString(spec.description()) + ",\"parameters\":{\"type\":\"object\","
                    + "\"properties\":{" + properties + "},\"required\":[" + required + "]}}";
                // A definition travels with every model call of the exchange.
                return new OfferedTool(spec.name(), json, estimateTokens(json) * modelCalls);
            })
            .toList();
    }

    /** Shared snapshot fields (assistant / LLM / prompt / timing) for a seeded exchange. */
    private LlmExchangeDto.LlmExchangeDtoBuilder baseExchange(SessionDto session, MessageDto answer,
        AssistantDto a) {
        Instant when = answer.getEventDate();
        return LlmExchangeDto.builder()
            .sessionId(session.getId())
            .messageId(answer.getId())
            .assistantId(a.getId())
            .assistantName(a.getName())
            .advancedRag(false)
            .categoryNames(a.getCategories() == null ?
                List.of() :
                a.getCategories().stream().map(c -> c.getName()).toList())
            .llmId(a.getLlm().getId())
            .llmName(a.getLlm().getName())
            .llmType(a.getLlm().getType())
            .promptId(a.getPrompt() != null ? a.getPrompt().getId() : null)
            .promptName(a.getPrompt() != null ? a.getPrompt().getName() : null)
            .promptContent(a.getPrompt() != null ? a.getPrompt().getContent() : null)
            .requestDate(when.plusSeconds(1))
            .responseDate(when.plusSeconds(4));
    }

    /** Minimal JSON string escaping for embedding prompt content in the seeded request payload. */
    private String jsonString(String value) {
        return "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "") + "\"";
    }
}
