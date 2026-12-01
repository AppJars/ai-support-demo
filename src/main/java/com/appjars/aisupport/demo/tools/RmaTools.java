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
package com.appjars.aisupport.demo.tools;

import dev.langchain4j.agent.tool.P;
import dev.langchain4j.agent.tool.Tool;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.context.annotation.Description;
import org.springframework.stereotype.Component;

/**
 * Internal tools over a fictional RMA desk, kept in memory: tickets opened here last until the
 * application restarts. Only the internal Support Assistant is assigned this class.
 */
@Component
@Description("Open and track RMA tickets for Zephyr One hardware faults")
public class RmaTools {

    private final AtomicInteger nextNumber = new AtomicInteger(2232);
    private final Map<String, String> tickets = new ConcurrentHashMap<>(Map.of(
            "RMA-2231", "ZO-2311-1093 | connector kit CK-27 | shipped, tracking LR-55810"));

    @Tool("Gets the status of an RMA ticket")
    public String getRmaStatus(@P("RMA ticket, such as RMA-2231") String rmaNumber) {
        final String key = rmaNumber == null ? "" : rmaNumber.strip().toUpperCase(Locale.ROOT);
        final String ticket = tickets.get(key);
        return ticket == null ? "No RMA ticket " + rmaNumber + " exists." : key + ": " + ticket;
    }

    @Tool("Opens an RMA ticket to replace a part of a Zephyr One once a hardware fault is confirmed")
    public String openRma(@P("serial number of the mower") String serialNumber,
            @P("part to replace, such as CK-27 or PowerCell L2") String part,
            @P("diagnosis that confirms the fault") String diagnosis) {
        final String key = "RMA-" + nextNumber.getAndIncrement();
        tickets.put(key, serialNumber + " | " + part + " | opened: " + diagnosis);
        return key + " opened for " + serialNumber + " (" + part + "). Logistics dispatches it within "
                + "one business day.";
    }
}
