package net.closecommand;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.argument;
import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;

import java.util.concurrent.CompletableFuture;

import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.text.Text;
import net.minecraft.util.Formatting;

public final class CloseCommand {

    private CloseCommand() {}

    /** Canonical, readable units shown in autocomplete (short forms still parse). */
    private static final String[][] UNIT_SUGGESTIONS = {
            {"seconds", "e.g. 30 seconds"},
            {"minutes", "e.g. 5 minutes"},
            {"hours", "e.g. 2 hours"},
            {"days", "e.g. 1 day"},
            {"weeks", "e.g. 1 week"},
            {"months", "30 days each"},
            {"years", "365 days each"},
            {"milliseconds", "e.g. 500 milliseconds"},
            {"safe", "save the world before quitting"},
    };

    /** Offered before any number is typed, to hint the shape of the command. */
    private static final String[][] EXAMPLE_SUGGESTIONS = {
            {"30s", "close in 30 seconds"},
            {"5m", "close in 5 minutes"},
            {"1h", "close in 1 hour"},
    };

    public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher) {
        dispatcher.register(
                literal("close")
                        .executes(ctx -> {
                            showUsage(ctx.getSource());
                            return 1;
                        })
                        .then(literal("cancel").executes(ctx -> cancel(ctx.getSource())))
                        .then(literal("status").executes(ctx -> status(ctx.getSource())))
                        .then(argument("time", StringArgumentType.greedyString())
                                .suggests(CloseCommand::suggest)
                                .executes(ctx -> run(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "time"))))
        );
    }

    private static int run(FabricClientCommandSource source, String input) {
        final TimeParser.Result result;
        try {
            result = TimeParser.parse(input);
        } catch (TimeParser.ParseException e) {
            source.sendError(Text.literal(e.getMessage()).formatted(Formatting.RED));
            return 0;
        }

        final long delayMs = Math.round(result.millis);
        final boolean safe = result.safe;
        final String pretty = TimeParser.humanize(result.millis);

        long replaced = CloseScheduler.schedule(delayMs, safe);

        if (replaced >= 0) {
            source.sendFeedback(Text.literal("Replaced the previous close ("
                    + TimeParser.humanize(replaced) + " was left).").formatted(Formatting.GRAY));
        }

        if (safe) {
            source.sendFeedback(Text.literal("Closing Minecraft in " + pretty + " (saving first).")
                    .formatted(Formatting.GREEN));
        } else {
            source.sendFeedback(Text.literal("Closing Minecraft in " + pretty + ".")
                    .formatted(Formatting.GOLD));
        }
        source.sendFeedback(Text.literal("/close cancel to stop.").formatted(Formatting.GRAY));

        return 1;
    }

    private static int cancel(FabricClientCommandSource source) {
        long remaining = CloseScheduler.cancel();
        if (remaining >= 0) {
            source.sendFeedback(Text.literal("Cancelled the scheduled close.")
                    .formatted(Formatting.GREEN));
        } else {
            source.sendFeedback(Text.literal("Nothing to cancel, no close is scheduled.")
                    .formatted(Formatting.GRAY));
        }
        return 1;
    }

    private static int status(FabricClientCommandSource source) {
        CloseScheduler.Status s = CloseScheduler.status();
        if (s == null) {
            source.sendFeedback(Text.literal("No close is scheduled.").formatted(Formatting.GRAY));
        } else {
            String suffix = s.safe ? " (saving first)" : "";
            source.sendFeedback(Text.literal("Close scheduled: " + TimeParser.humanize(s.remainingMs)
                    + " remaining" + suffix).formatted(Formatting.GREEN));
        }
        return 1;
    }

    private static void showUsage(FabricClientCommandSource source) {
        source.sendFeedback(Text.literal("Usage: /close <time> [safe]").formatted(Formatting.AQUA));
        source.sendFeedback(Text.literal("  /close status  or  /close cancel")
                .formatted(Formatting.GRAY));
        source.sendFeedback(Text.literal("Examples: /close 5 minutes,  /close 5h,  /close 90s safe")
                .formatted(Formatting.GRAY));
    }

    private static CompletableFuture<Suggestions> suggest(
            CommandContext<FabricClientCommandSource> ctx, SuggestionsBuilder builder) {
        String remaining = builder.getRemaining();
        int lastSpace = remaining.lastIndexOf(' ');
        String lastWord = (lastSpace >= 0 ? remaining.substring(lastSpace + 1) : remaining).toLowerCase();
        String before = lastSpace >= 0 ? remaining.substring(0, lastSpace) : "";

        // Place suggestions at the start of the word currently being typed.
        SuggestionsBuilder offset = builder.createOffset(builder.getStart() + lastSpace + 1);

        // Once a number has been typed, suggest units (and the safe flag).
        // Before that, hint a few example durations instead of the whole list.
        boolean hasNumber = anyDigit(before) || startsWithDigit(lastWord);
        String[][] pool = hasNumber ? UNIT_SUGGESTIONS : EXAMPLE_SUGGESTIONS;

        for (String[] entry : pool) {
            if (entry[0].startsWith(lastWord)) {
                offset.suggest(entry[0], Text.literal(entry[1]));
            }
        }
        return offset.buildFuture();
    }

    private static boolean anyDigit(String s) {
        for (int i = 0; i < s.length(); i++) {
            if (Character.isDigit(s.charAt(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsWithDigit(String s) {
        return !s.isEmpty() && Character.isDigit(s.charAt(0));
    }
}
