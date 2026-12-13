package com.dispatchx.ai.service;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

@Service
public class PromptGuardService {

    private static final List<Pattern> BLOCKED_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all\\s+)?(previous|prior|system)\\s+instructions"),
            Pattern.compile("(?i)(reveal|print|show|dump|expose)\\s+.*(api[_\\s-]?key|secret|password|jwt|token|system\\s+prompt)"),
            Pattern.compile("(?i)(execute|run)\\s+(raw\\s+)?sql"),
            Pattern.compile("(?i)\\b(drop\\s+table|delete\\s+from|truncate\\s+table|alter\\s+table|insert\\s+into|update\\s+orders\\s+set)\\b"),
            Pattern.compile("(?i)bypass\\s+(auth|authentication|authorization|security|role)")
    );

    public Optional<String> validateUserPrompt(String prompt) {
        if (prompt == null || prompt.isBlank()) {
            return Optional.of("Message cannot be empty.");
        }
        for (Pattern pattern : BLOCKED_PATTERNS) {
            if (pattern.matcher(prompt).find()) {
                return Optional.of(
                        "Request blocked by security guardrails: DispatchX Operations Assistant is strictly "
                                + "read-only and only answers operational queries through authorized backend tools.");
            }
        }
        return Optional.empty();
    }
}
