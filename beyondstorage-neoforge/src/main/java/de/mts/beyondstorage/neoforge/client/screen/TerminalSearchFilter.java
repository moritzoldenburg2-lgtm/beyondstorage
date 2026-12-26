package de.mts.beyondstorage.neoforge.client.screen;

import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * Pure, headless-testable multi-token search parser and matcher for the Terminal {@code STORAGE}
 * and {@code RECIPES & KERNELS} tabs.
 *
 * <p>Supported token prefixes (space-separated, logical AND, case-insensitive):
 * <ul>
 *     <li>{@code @mod} — matches {@link Identifier#getNamespace()}</li>
 *     <li>{@code #tag} — matches any tag identifier or tag path on the entry</li>
 *     <li>{@code $tooltip} — matches any tooltip line on the entry</li>
 *     <li>plain text — matches display name, registry path, or full registry ID</li>
 * </ul>
 */
public final class TerminalSearchFilter {
    public static final int VIEW_ALL = 0;
    public static final int VIEW_STOCK_ONLY = 1;
    public static final int VIEW_CRAFTABLE = 2;

    private static final int KIND_PLAIN = 0;
    private static final int KIND_MOD = 1;
    private static final int KIND_TAG = 2;
    private static final int KIND_TOOLTIP = 3;

    /**
     * Evaluates Tab 0 view-mode visibility. In {@link #VIEW_STOCK_ONLY}, blank queries hide
     * {@code amount <= 0} entries, while non-blank queries automatically surface matching
     * zero-stock {@code craftable} entries (Cyan {@code +} marker).
     */
    public static boolean matchesViewMode(int viewMode, long amount, boolean craftable, boolean hasSearchQuery) {
        return switch (viewMode) {
            case VIEW_STOCK_ONLY -> amount > 0L || (hasSearchQuery && craftable);
            case VIEW_CRAFTABLE -> craftable;
            default -> true;
        };
    }

    public record SearchTarget(
            Identifier resourceId,
            String displayName,
            Collection<String> tags,
            List<String> tooltipLines
    ) {
        public SearchTarget(Identifier resourceId, String displayName) {
            this(resourceId, displayName, List.of(), List.of());
        }
    }

    private record Token(int kind, String valueLower) {
    }

    public static final class CompiledQuery {
        private static final CompiledQuery EMPTY = new CompiledQuery(List.of());

        private final List<Token> tokens;

        private CompiledQuery(List<Token> tokens) {
            this.tokens = tokens;
        }

        public boolean isEmpty() {
            return this.tokens.isEmpty();
        }

        public boolean matches(SearchTarget target) {
            if (this.tokens.isEmpty()) {
                return true;
            }
            for (int i = 0; i < this.tokens.size(); i++) {
                if (!matchesToken(this.tokens.get(i), target)) {
                    return false;
                }
            }
            return true;
        }

        public boolean matches(
                Identifier resourceId,
                String displayNameLower,
                List<String> tagsLower,
                List<String> tooltipLinesLower
        ) {
            if (this.tokens.isEmpty()) {
                return true;
            }
            for (int i = 0; i < this.tokens.size(); i++) {
                if (!matchesPreLowered(this.tokens.get(i), resourceId, displayNameLower, tagsLower, tooltipLinesLower)) {
                    return false;
                }
            }
            return true;
        }

        private static boolean matchesToken(Token token, SearchTarget target) {
            String v = token.valueLower;
            return switch (token.kind) {
                case KIND_MOD -> target.resourceId().getNamespace().toLowerCase(Locale.ROOT).contains(v);
                case KIND_TAG -> {
                    for (String tag : target.tags()) {
                        if (tag.toLowerCase(Locale.ROOT).contains(v)) {
                            yield true;
                        }
                    }
                    yield false;
                }
                case KIND_TOOLTIP -> {
                    for (String line : target.tooltipLines()) {
                        if (line.toLowerCase(Locale.ROOT).contains(v)) {
                            yield true;
                        }
                    }
                    yield false;
                }
                default -> target.displayName().toLowerCase(Locale.ROOT).contains(v)
                        || target.resourceId().getPath().toLowerCase(Locale.ROOT).contains(v)
                        || target.resourceId().toString().toLowerCase(Locale.ROOT).contains(v);
            };
        }

        private static boolean matchesPreLowered(
                Token token,
                Identifier resourceId,
                String displayNameLower,
                List<String> tagsLower,
                List<String> tooltipLinesLower
        ) {
            String v = token.valueLower;
            return switch (token.kind) {
                case KIND_MOD -> resourceId.getNamespace().toLowerCase(Locale.ROOT).contains(v);
                case KIND_TAG -> {
                    for (int i = 0; i < tagsLower.size(); i++) {
                        if (tagsLower.get(i).contains(v)) {
                            yield true;
                        }
                    }
                    yield false;
                }
                case KIND_TOOLTIP -> {
                    for (int i = 0; i < tooltipLinesLower.size(); i++) {
                        if (tooltipLinesLower.get(i).contains(v)) {
                            yield true;
                        }
                    }
                    yield false;
                }
                default -> displayNameLower.contains(v)
                        || resourceId.getPath().toLowerCase(Locale.ROOT).contains(v)
                        || resourceId.toString().toLowerCase(Locale.ROOT).contains(v);
            };
        }
    }

    private TerminalSearchFilter() {
    }

    public static CompiledQuery compile(@Nullable String rawQuery) {
        if (rawQuery == null || rawQuery.isBlank()) {
            return CompiledQuery.EMPTY;
        }
        String trimmed = rawQuery.trim();
        String[] parts = trimmed.split("\\s+");
        List<Token> tokens = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            char first = part.charAt(0);
            if (first == '@') {
                String val = part.substring(1).toLowerCase(Locale.ROOT);
                if (!val.isEmpty()) {
                    tokens.add(new Token(KIND_MOD, val));
                }
            } else if (first == '#') {
                String val = part.substring(1).toLowerCase(Locale.ROOT);
                if (!val.isEmpty()) {
                    tokens.add(new Token(KIND_TAG, val));
                }
            } else if (first == '$') {
                String val = part.substring(1).toLowerCase(Locale.ROOT);
                if (!val.isEmpty()) {
                    tokens.add(new Token(KIND_TOOLTIP, val));
                }
            } else {
                tokens.add(new Token(KIND_PLAIN, part.toLowerCase(Locale.ROOT)));
            }
        }
        return tokens.isEmpty() ? CompiledQuery.EMPTY : new CompiledQuery(List.copyOf(tokens));
    }

    public static boolean matches(@Nullable String rawQuery, SearchTarget target) {
        return compile(rawQuery).matches(target);
    }
}
