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

import com.appjars.aisupport.business.service.AssistantService;
import com.appjars.aisupport.business.service.CategoryService;
import com.appjars.aisupport.business.service.DocumentService;
import com.appjars.aisupport.business.service.LlmService;
import com.appjars.aisupport.business.service.PromptService;
import com.appjars.aisupport.business.service.integrations.channel.ChannelService;
import com.appjars.aisupport.common.LlmType;
import com.appjars.aisupport.demo.tools.MowerRegistryTools;
import com.appjars.aisupport.demo.tools.RmaTools;
import com.appjars.aisupport.model.AssistantDto;
import com.appjars.aisupport.model.CategoryDto;
import com.appjars.aisupport.model.DocumentDto;
import com.appjars.aisupport.model.LlmDto;
import com.appjars.aisupport.model.PromptDto;
import com.appjars.aisupport.model.ToolAssignmentDto;
import com.appjars.aisupport.model.filters.AssistantFilter;
import com.appjars.aisupport.model.filters.DocumentFilter;
import com.appjars.aisupport.model.integrations.channel.ChannelDto;
import com.appjars.aisupport.model.integrations.channel.FacebookChannelDto;
import com.appjars.aisupport.model.integrations.channel.InstagramChannelDto;
import com.appjars.aisupport.model.integrations.channel.WebChannelDto;
import com.appjars.aisupport.model.integrations.channel.WhatsappChannelDto;
import com.appjars.service.HasLogger;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * Seeds the demo data on first startup so the app is usable and compelling immediately. It creates a
 * small but complete catalog:
 * <ul>
 * <li>four <b>LLMs</b>: a working local Ollama model and disabled <b>OpenAI</b>, <b>Anthropic</b>
 * and <b>Gemini</b> placeholders the evaluator can complete with their own key, each declaring the
 * content types its model accepts;</li>
 * <li>three <b>prompts</b> written in Markdown, each with a few revisions to showcase the revision
 * history;</li>
 * <li>two knowledge-base <b>categories</b>, each with its own fictional <b>document</b>;</li>
 * <li>three <b>assistants</b>: a General Assistant (plain chat, no tools) and two document-grounded
 * support assistants — one customer-facing, one internal — bound to different categories so their
 * answers differ. The customer one is assigned the whole {@link MowerRegistryTools} class; the
 * internal one the {@link RmaTools} class plus the single {@code lookUpMower} tool, showing both
 * kinds of tool assignment.</li>
 * <li>one <b>channel</b> of each built-in type — WhatsApp, Facebook, Instagram and Web — with
 * made-up credentials, so the Channels view shows how they look. None is connected to a provider,
 * and the embedded chat a Web channel serves is disabled in the demo.</li>
 * </ul>
 * Once the catalog exists, {@link DemoConversationSeeder} adds a couple of pre-built conversations
 * and a matching LLM Inspector exchange. Every entity is created only if missing, so restarts are
 * safe. No LLM is ever called to produce the data (only the documents are embedded at startup).
 */
@Component
@RequiredArgsConstructor
public class DemoDataInitializer implements HasLogger {

    // LLMs -------------------------------------------------------------------------------------
    private static final String LLM_NAME = "llama3.2:3b";
    // llama3.2:3b reads text only, which is what the model catalog would prefill for it as well.
    private static final String LLM_CONFIGURATION =
        "{\"host\":\"http://localhost\",\"port\":\"11434\",\"modelName\":\"llama3.2:3b\","
            + "\"contentTypes\":[\"TEXT\"]}";

    // Disabled placeholders: the evaluator fills in the key and model to switch the demo to a hosted
    // provider. OpenAI goes through the Responses API, the one its reasoning models call tools with.
    private static final String OPENAI_LLM_NAME = "OpenAI (add your key)";
    private static final String OPENAI_CONFIGURATION =
        "{\"key\":\"<YOUR_API_KEY>\",\"modelName\":\"<YOUR_OPENAI_MODEL>\","
            + "\"url\":\"https://api.openai.com/v1\",\"api\":\"RESPONSES\",\"reasoningEffort\":\"low\","
            + "\"imageDetail\":\"high\",\"contentTypes\":[\"TEXT\",\"IMAGE\",\"PDF\"]}";

    private static final String ANTHROPIC_LLM_NAME = "Anthropic (add your key)";
    private static final String ANTHROPIC_CONFIGURATION =
        "{\"key\":\"<YOUR_API_KEY>\",\"modelName\":\"<YOUR_CLAUDE_MODEL>\","
            + "\"contentTypes\":[\"TEXT\",\"IMAGE\",\"PDF\"]}";

    private static final String GEMINI_LLM_NAME = "Gemini (add your key)";
    private static final String GEMINI_CONFIGURATION =
        "{\"key\":\"<YOUR_API_KEY>\",\"modelName\":\"<YOUR_GEMINI_MODEL>\","
            + "\"contentTypes\":[\"TEXT\",\"IMAGE\",\"AUDIO\",\"VIDEO\",\"PDF\"]}";

    // Knowledge base ---------------------------------------------------------------------------
    private static final String CUSTOMER_CATEGORY_NAME = "Product Knowledge Base";
    private static final String CUSTOMER_DOCUMENT_NAME = "Zephyr One Support Guide";
    private static final String CUSTOMER_DOCUMENT_RESOURCE = "documents/zephyr-one-support.md";

    private static final String INTERNAL_CATEGORY_NAME = "Internal Support Playbook";
    private static final String INTERNAL_DOCUMENT_NAME = "Zephyr One Internal Playbook";
    private static final String INTERNAL_DOCUMENT_RESOURCE = "documents/zephyr-one-internal-playbook.md";

    // Prompts are written in Markdown (it renders in the editor and in chat) and seeded with later
    // revisions so the revision history has something to show. ai-support puts its own fixed rules
    // before every prompt, so these only describe the assistant itself.
    private static final String GENERAL_PROMPT_NAME = "General Prompt";
    private static final String GENERAL_PROMPT_V1 = """
        You are a friendly, general-purpose AI assistant.

        - Answer clearly and concisely.
        - Use **Markdown** (lists, headings, `code`) when it makes the answer easier to read.""";
    private static final String GENERAL_PROMPT_V2 = GENERAL_PROMPT_V1 + """


        - If you are not sure about something, say so instead of guessing.""";

    private static final String CUSTOMER_PROMPT_NAME = "Support Prompt — Customer";
    private static final String CUSTOMER_PROMPT_V1 = """
        ## Role
        You are the customer-support assistant for the **Zephyr One** robotic lawn mower by **Lumen Robotics**.

        ## Rules
        - Answer using **only** the information in the retrieved documents.
        - If the answer is not in those documents, say you don't have that information and suggest
          contacting Lumen Robotics support.
        - Be concise and precise, and mention the specific figure, code or step when relevant.""";
    private static final String CUSTOMER_PROMPT_V2 = CUSTOMER_PROMPT_V1 + """


        - Greet the customer and keep a warm, reassuring tone.""";
    private static final String CUSTOMER_PROMPT_V3 = CUSTOMER_PROMPT_V2 + """

        - When the customer gives a serial number, check that mower's warranty with your tools
          instead of estimating it from the guide.""";

    private static final String INTERNAL_PROMPT_NAME = "Support Prompt — Internal";
    private static final String INTERNAL_PROMPT_V1 = """
        ## Role
        You are the **internal support assistant** for Lumen Robotics agents handling Zephyr One cases.

        ## Rules
        - Answer using **only** the internal support playbook provided.
        - Give the agent the exact escalation tier, RMA rule, part code or approval limit that applies.
        - Be precise and terse. This guidance is internal — never phrase it as customer-facing copy.""";
    private static final String INTERNAL_PROMPT_V2 = INTERNAL_PROMPT_V1 + """


        - Call out explicitly when a case must be escalated to the Support Lead.""";
    private static final String INTERNAL_PROMPT_V3 = INTERNAL_PROMPT_V2 + """

        - Look a mower up by its serial number before advising, and open an RMA with the RMA tools
          only once the playbook's diagnosis confirms a hardware fault.""";

    // Assistants ---------------------------------------------------------------------------------
    private static final String GENERAL_ASSISTANT_NAME = "General Assistant";
    private static final String CUSTOMER_ASSISTANT_NAME = "Support Assistant";
    private static final String INTERNAL_ASSISTANT_NAME = "Support Assistant (Internal)";

    private final DocumentService documentService;
    private final CategoryService categoryService;
    private final LlmService llmService;
    private final PromptService promptService;
    private final AssistantService assistantService;
    private final ChannelService channelService;
    private final DemoConversationSeeder conversationSeeder;

    // Channels -----------------------------------------------------------------------------------
    // Made-up identifiers and tokens: the channels show up in the UI but reach no provider.
    private static final String FAKE_ACCESS_TOKEN = "demo-token-not-valid";
    private static final String WHATSAPP_CHANNEL_NAME = "Lumen WhatsApp";
    private static final String FACEBOOK_CHANNEL_NAME = "Lumen Facebook";
    private static final String INSTAGRAM_CHANNEL_NAME = "Lumen Instagram";
    private static final String WEB_CHANNEL_NAME = "Lumen website";
    private static final String FACEBOOK_PAGE_ID = "100000000000002";

    // Tool beans are assigned by their Spring bean name, tools by their method name.
    private static final String MOWER_TOOLS_BEAN = "mowerRegistryTools";
    private static final String RMA_TOOLS_BEAN = "rmaTools";
    private static final String LOOK_UP_MOWER_TOOL = "lookUpMower";

    /** One revision of a seeded prompt: who saved it, why, and what it said. */
    private record Revision(String author, String comment, String content) {}

    @EventListener(ApplicationReadyEvent.class)
    public void initialize() {
        LlmDto llm = getOrCreateLlm();
        getOrCreatePlaceholder(OPENAI_LLM_NAME, LlmType.OPEN_AI, OPENAI_CONFIGURATION);
        getOrCreatePlaceholder(ANTHROPIC_LLM_NAME, LlmType.ANTHROPIC, ANTHROPIC_CONFIGURATION);
        getOrCreatePlaceholder(GEMINI_LLM_NAME, LlmType.GEMINI, GEMINI_CONFIGURATION);

        PromptDto generalPrompt = getOrCreatePrompt(GENERAL_PROMPT_NAME,
            new Revision("system", "Initial version", GENERAL_PROMPT_V1),
            new Revision("Marcus", "Added a note about admitting uncertainty", GENERAL_PROMPT_V2));
        PromptDto customerPrompt = getOrCreatePrompt(CUSTOMER_PROMPT_NAME,
            new Revision("system", "Initial version", CUSTOMER_PROMPT_V1),
            new Revision("Marcus", "Added a warmer customer tone", CUSTOMER_PROMPT_V2),
            new Revision("Marcus", "Check warranties with the mower registry tools", CUSTOMER_PROMPT_V3));
        PromptDto internalPrompt = getOrCreatePrompt(INTERNAL_PROMPT_NAME,
            new Revision("system", "Initial version", INTERNAL_PROMPT_V1),
            new Revision("Marcus", "Ask agents to flag Support Lead escalations", INTERNAL_PROMPT_V2),
            new Revision("Olivia", "Open RMAs with the RMA tools", INTERNAL_PROMPT_V3));

        CategoryDto customerCategory = getOrCreateCategory(CUSTOMER_CATEGORY_NAME,
            "Fictional customer-facing Zephyr One documentation used to demonstrate RAG");
        CategoryDto internalCategory = getOrCreateCategory(INTERNAL_CATEGORY_NAME,
            "Fictional internal agent playbook, grounding a separate admin support assistant");
        getOrCreateDocument(CUSTOMER_DOCUMENT_NAME, CUSTOMER_DOCUMENT_RESOURCE, customerCategory);
        getOrCreateDocument(INTERNAL_DOCUMENT_NAME, INTERNAL_DOCUMENT_RESOURCE, internalCategory);

        // General Assistant is the default, so the first chat works instantly without depending on
        // the documents having finished embedding.
        AssistantDto general = getOrCreateAssistant(GENERAL_ASSISTANT_NAME, true, llm,
            generalPrompt, List.of(), List.of());
        AssistantDto customerSupport = getOrCreateAssistant(CUSTOMER_ASSISTANT_NAME, false, llm,
            customerPrompt, List.of(customerCategory),
            List.of(ToolAssignmentDto.ofBean(MOWER_TOOLS_BEAN)));
        getOrCreateAssistant(INTERNAL_ASSISTANT_NAME, false, llm, internalPrompt,
            List.of(internalCategory),
            List.of(ToolAssignmentDto.ofBean(RMA_TOOLS_BEAN), ToolAssignmentDto.ofTool(LOOK_UP_MOWER_TOOL)));

        // Channels hand their conversations to the customer support assistant. Instagram starts
        // disabled, to show both states.
        ChannelDto whatsapp = getOrCreateChannel(WhatsappChannelDto.builder()
            .name(WHATSAPP_CHANNEL_NAME).enabled(true).assistant(customerSupport)
            .phoneNumber("15550102277").metaPhoneId("100000000000001")
            .accessToken(FAKE_ACCESS_TOKEN).build());
        getOrCreateChannel(FacebookChannelDto.builder()
            .name(FACEBOOK_CHANNEL_NAME).enabled(true).assistant(customerSupport)
            .pageId(FACEBOOK_PAGE_ID).accessToken(FAKE_ACCESS_TOKEN).build());
        getOrCreateChannel(InstagramChannelDto.builder()
            .name(INSTAGRAM_CHANNEL_NAME).enabled(false).assistant(customerSupport)
            .instagramAccountId("17800000000000003").pageId(FACEBOOK_PAGE_ID)
            .accessToken(FAKE_ACCESS_TOKEN).build());
        ChannelDto web = getOrCreateChannel(WebChannelDto.builder()
            .name(WEB_CHANNEL_NAME).enabled(true).assistant(customerSupport)
            .origin("https://www.lumen.example").build());

        // Pre-build the conversations (and their inspector exchanges) once the catalog is ready. The
        // customer support assistant grounds the RAG, tool and channel showcases; the general
        // assistant backs the non-RAG conversation.
        conversationSeeder.seed(general, customerSupport, whatsapp, web);
    }

    private LlmDto getOrCreateLlm() {
        return llmService.findAll().stream()
            .filter(l -> LLM_NAME.equals(l.getName()))
            .findFirst()
            .orElseGet(() -> {
                LlmDto llm = LlmDto.builder()
                    .name(LLM_NAME)
                    .enabled(true)
                    .system(false)
                    .type(LlmType.OLLAMA)
                    .configuration(LLM_CONFIGURATION)
                    .build();
                llm.setId(llmService.save(llm));
                logger().info("Created LLM '{}'.", LLM_NAME);
                return llm;
            });
    }

    /** Seeds a disabled LLM so the evaluator can see how to switch the demo to a hosted provider. */
    private void getOrCreatePlaceholder(String name, LlmType type, String configuration) {
        boolean exists = llmService.findAll().stream().anyMatch(l -> name.equals(l.getName()));
        if (exists) {
            return;
        }
        LlmDto llm = LlmDto.builder()
            .name(name)
            .enabled(false)
            .system(false)
            .type(type)
            .configuration(configuration)
            .build();
        llmService.save(llm);
        logger().info("Created disabled {} placeholder LLM.", type.getLabel());
    }

    /**
     * Gets or creates a prompt, saving each revision in turn on first creation so the revision
     * history is populated. {@link PromptService#saveWithComment} records each revision via Envers.
     */
    private PromptDto getOrCreatePrompt(String name, Revision... revisions) {
        return promptService.findAll().stream()
            .filter(p -> name.equals(p.getName()))
            .findFirst()
            .orElseGet(() -> {
                PromptDto prompt = PromptDto.builder().name(name).enabled(true).build();
                for (Revision revision : revisions) {
                    prompt.setContent(revision.content());
                    prompt = promptService.saveWithComment(prompt, revision.author(), revision.comment());
                }
                logger().info("Created prompt '{}' with {} revisions.", name, revisions.length);
                return prompt;
            });
    }

    private CategoryDto getOrCreateCategory(String name, String description) {
        return categoryService.findByName(name).orElseGet(() -> {
            CategoryDto category = CategoryDto.builder()
                .name(name)
                .description(description)
                .enabled(true)
                .build();
            category.setId(categoryService.save(category));
            logger().info("Created category '{}'.", name);
            return category;
        });
    }

    private AssistantDto getOrCreateAssistant(String name, boolean defaultAssistant, LlmDto llm,
        PromptDto prompt, List<CategoryDto> categories, List<ToolAssignmentDto> tools) {
        return assistantService.findByFilter(AssistantFilter.builder().name(name).build())
            .stream().findFirst()
            .orElseGet(() -> {
                AssistantDto assistant = AssistantDto.builder()
                    .name(name)
                    .enabled(true)
                    .defaultAssistant(defaultAssistant)
                    .llm(llm)
                    .prompt(prompt)
                    .categories(new ArrayList<>(categories))
                    .toolAssignments(new ArrayList<>(tools))
                    .build();
                assistant.setId(assistantService.save(assistant));
                logger().info("Created assistant '{}'.", name);
                return assistant;
            });
    }

    private ChannelDto getOrCreateChannel(ChannelDto channel) {
        return channelService.findAll().stream()
            .filter(c -> channel.getName().equals(c.getName()))
            .findFirst()
            .orElseGet(() -> {
                channel.setId(channelService.save(channel));
                logger().info("Created channel '{}'.", channel.getName());
                return channel;
            });
    }

    private DocumentDto getOrCreateDocument(String name, String resource, CategoryDto category) {
        List<DocumentDto> documents =
            documentService.findByFilter(DocumentFilter.builder().nameLike(name).build());
        if (!documents.isEmpty()) {
            return documents.get(0);
        }
        try {
            // Copy the resource to a temp file: ClassPathResource.getFile() fails when the app runs
            // from a packaged jar (the resource is nested inside the jar, not on the file system),
            // and DocumentDto only accepts a File.
            File file = File.createTempFile("zephyr-", ".md");
            file.deleteOnExit();
            try (InputStream in = new ClassPathResource(resource).getInputStream()) {
                Files.copy(in, file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            DocumentDto document = DocumentDto.builder()
                .name(name)
                .enabled(true)
                .file(file)
                .externalId(resource)
                .build();
            document.setId(documentService.addDocument(document, List.of(category)));
            logger().info("Embedded document '{}'.", name);
            return document;
        } catch (IOException e) {
            logger().error("Failed to load {} from classpath.", resource, e);
            return null;
        }
    }
}
