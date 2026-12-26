package com.servidor.rangos;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.scores.PlayerTeam;

public class Rangos implements ModInitializer {

    // El tabulador ordena por el nombre del equipo: r1 arriba, r6 abajo.
    private enum Rango {
        ADMIN("admin", "r1_admin", "[ADMIN]", "red"),
        MOD_PLUS("mod+", "r2_modplus", "[MOD+]", "dark_green"),
        MOD("mod", "r3_mod", "[MOD]", "dark_green"),
        MIEMBRO_PLUS("miembro+", "r4_miembroplus", "[MIEMBRO+]", "aqua"),
        MIEMBRO("miembro", "r5_miembro", "[MIEMBRO]", "green"),
        INVITADO("invitado", "r6_invitado", "[INVITADO]", "yellow");

        final String comando, equipo, etiqueta, color;

        Rango(String comando, String equipo, String etiqueta, String color) {
            this.comando = comando;
            this.equipo = equipo;
            this.etiqueta = etiqueta;
            this.color = color;
        }
    }

    // Cada rango tiene un segundo equipo, igual pero con calavera.
    private static final String CALAVERA = "_c";

    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(Rangos::crearEquipos);

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
            String nombre = handler.getPlayer().getScoreboardName();
            // Sin equipo = jugador nuevo (o sin rango): recibe MIEMBRO.
            if (server.getScoreboard().getPlayersTeam(nombre) == null) {
                ejecutar(server, "team join " + Rango.MIEMBRO.equipo + " " + nombre);
            }
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registry, environment) -> {
            var jugador = Commands.argument("jugador", EntityArgument.player());
            for (Rango rango : Rango.values()) {
                jugador.then(Commands.literal(rango.comando)
                        .executes(ctx -> darRango(ctx, rango)));
            }
            dispatcher.register(Commands.literal("rango").then(jugador));

            dispatcher.register(Commands.literal("calavera")
                    .then(Commands.argument("jugador", EntityArgument.player())
                            .executes(Rangos::alternarCalavera)));
        });
    }

    private static void crearEquipos(MinecraftServer server) {
        for (Rango r : Rango.values()) {
            for (boolean calavera : new boolean[] {false, true}) {
                String equipo = r.equipo + (calavera ? CALAVERA : "");
                ejecutar(server, "team add " + equipo);
                ejecutar(server, "team modify " + equipo + " prefix "
                        + "{text:\"" + r.etiqueta + " \",color:\"" + r.color + "\",bold:true}");
                ejecutar(server, "team modify " + equipo + " suffix "
                        + (calavera ? "{text:\" \u2620\",color:\"gray\"}" : "{text:\"\"}"));
            }
        }
    }

    // Usa el mismo /team vanilla, sin llenar el chat de mensajes.
    private static void ejecutar(MinecraftServer server, String comando) {
        server.getCommands().performPrefixedCommand(
                server.createCommandSourceStack().withSuppressedOutput(), comando);
    }

    // Permitido: consola, jugadores con OP y jugadores con rango ADMIN.
    private static boolean autorizado(CommandSourceStack source) {
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        ServerPlayer player = source.getPlayer();
        if (player != null) {
            PlayerTeam equipo = source.getServer().getScoreboard()
                    .getPlayersTeam(player.getScoreboardName());
            if (equipo != null && equipo.getName().startsWith(Rango.ADMIN.equipo)) {
                return true;
            }
        }
        source.sendFailure(Component.literal("No tienes permiso para usar este comando."));
        return false;
    }

    private static int darRango(CommandContext<CommandSourceStack> ctx, Rango rango)
            throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!autorizado(source)) return 0;

        String nombre = EntityArgument.getPlayer(ctx, "jugador").getScoreboardName();
        PlayerTeam actual = source.getServer().getScoreboard().getPlayersTeam(nombre);
        boolean calavera = actual != null && actual.getName().endsWith(CALAVERA);

        ejecutar(source.getServer(),
                "team join " + rango.equipo + (calavera ? CALAVERA : "") + " " + nombre);
        source.sendSuccess(() -> Component.literal(
                nombre + " ahora tiene el rango " + rango.etiqueta), true);
        return 1;
    }

    private static int alternarCalavera(CommandContext<CommandSourceStack> ctx)
            throws CommandSyntaxException {
        CommandSourceStack source = ctx.getSource();
        if (!autorizado(source)) return 0;

        String nombre = EntityArgument.getPlayer(ctx, "jugador").getScoreboardName();
        PlayerTeam actual = source.getServer().getScoreboard().getPlayersTeam(nombre);
        String equipo = actual == null ? Rango.MIEMBRO.equipo : actual.getName();
        String nuevo = equipo.endsWith(CALAVERA)
                ? equipo.substring(0, equipo.length() - CALAVERA.length())
                : equipo + CALAVERA;

        ejecutar(source.getServer(), "team join " + nuevo + " " + nombre);
        source.sendSuccess(() -> Component.literal("Calavera cambiada para " + nombre), true);
        return 1;
    }
}
