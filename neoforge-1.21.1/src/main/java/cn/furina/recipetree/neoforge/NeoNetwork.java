package cn.furina.recipetree.neoforge;

import cn.furina.recipetree.RecipeTree;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/** Client -> server extraction request (native replacement/interop point for 精妙操作). */
public final class NeoNetwork {

    private static final ResourceLocation CHANNEL = ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "take");

    private NeoNetwork() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(TakeItemsPayload.TYPE, TakeItemsPayload.STREAM_CODEC, TakeItemsPayload::handle);
        registrar.playToServer(AvailabilityRequestPayload.TYPE, AvailabilityRequestPayload.STREAM_CODEC, AvailabilityRequestPayload::handle);
        registrar.playToServer(ServerCraftPayload.TYPE, ServerCraftPayload.STREAM_CODEC, ServerCraftPayload::handle);
        registrar.playToClient(ServerCraftResultPayload.TYPE, ServerCraftResultPayload.STREAM_CODEC, ServerCraftResultPayload::handle);
        registrar.playToClient(AvailabilityResponsePayload.TYPE, AvailabilityResponsePayload.STREAM_CODEC, AvailabilityResponsePayload::handle);
        registrar.playToServer(Ae2CraftPayload.TYPE, Ae2CraftPayload.STREAM_CODEC, Ae2CraftPayload::handle);
    }

    public static ResourceLocation channelId() {
        return CHANNEL;
    }

    public static boolean serverHasChannel() {
        var connection = net.minecraft.client.Minecraft.getInstance().getConnection();
        if (connection == null) {
            return false;
        }
        try {
            return net.neoforged.neoforge.network.registration.NetworkRegistry.hasChannel(
                    connection.getConnection(), net.minecraft.network.ConnectionProtocol.PLAY, CHANNEL);
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static boolean sendServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        if (recipeIds.isEmpty() || net.minecraft.client.Minecraft.getInstance().getConnection() == null) {
            return false;
        }
        PacketDistributor.sendToServer(new ServerCraftPayload(new java.util.ArrayList<>(recipeIds),
                new java.util.ArrayList<>(times)));
        return true;
    }

    /** Server -> client: progress of the server-side craft job. */
    public static void sendServerCraftResult(ServerPlayer player, int made, boolean done) {
        PacketDistributor.sendToPlayer(player, new ServerCraftResultPayload(made, done));
    }

    /** Client -> server: stop the running server-side craft job. */
    public static void cancelServerCraft() {
        if (net.minecraft.client.Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new ServerCraftPayload(new java.util.ArrayList<>(), new java.util.ArrayList<>()));
        }
    }

    public static void sendAvailabilityRequest(java.util.Set<String> itemIds) {
        if (!itemIds.isEmpty() && net.minecraft.client.Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new AvailabilityRequestPayload(new java.util.ArrayList<>(itemIds)));
        }
    }

    public static boolean sendAe2Craft(String itemId, int amount) {
        if (itemId == null || itemId.isEmpty() || amount <= 0
                || net.minecraft.client.Minecraft.getInstance().getConnection() == null) {
            return false;
        }
        PacketDistributor.sendToServer(new Ae2CraftPayload(itemId, Math.min(amount, 1_000_000)));
        return true;
    }

    public static void sendTakeRequest(String itemId, int count) {
        sendTakeRequest(java.util.Map.of(itemId, Math.max(1, count)));
    }

    public static void sendTakeRequest(java.util.Map<String, Integer> items) {
        if (!items.isEmpty() && net.minecraft.client.Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new TakeItemsPayload(new java.util.HashMap<>(items)));
        }
    }

    public record TakeItemsPayload(java.util.Map<String, Integer> items) implements CustomPacketPayload {

        public static final Type<TakeItemsPayload> TYPE = new Type<>(CHANNEL);

        public static final StreamCodec<RegistryFriendlyByteBuf, TakeItemsPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
                        TakeItemsPayload::items,
                        TakeItemsPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(TakeItemsPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    ServerExtraction.takeAll(player, payload.items());
                }
            });
        }
    }

    public record AvailabilityRequestPayload(java.util.List<String> ids) implements CustomPacketPayload {

        public static final Type<AvailabilityRequestPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "avail_req"));

        public static final StreamCodec<RegistryFriendlyByteBuf, AvailabilityRequestPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.collection(java.util.ArrayList::new, ByteBufCodecs.STRING_UTF8),
                        AvailabilityRequestPayload::ids,
                        AvailabilityRequestPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(AvailabilityRequestPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    java.util.Map<String, Integer> counts = ServerExtraction.count(player, payload.ids());
                    PacketDistributor.sendToPlayer(player, new AvailabilityResponsePayload(counts));
                }
            });
        }
    }

    public record AvailabilityResponsePayload(java.util.Map<String, Integer> counts) implements CustomPacketPayload {

        public static final Type<AvailabilityResponsePayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "avail_res"));

        public static final StreamCodec<RegistryFriendlyByteBuf, AvailabilityResponsePayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.map(java.util.HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT),
                        AvailabilityResponsePayload::counts,
                        AvailabilityResponsePayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(AvailabilityResponsePayload payload, IPayloadContext context) {
            context.enqueueWork(() -> cn.furina.recipetree.craft.Availability.accept(payload.counts()));
        }
    }

    public record ServerCraftPayload(java.util.List<String> recipeIds, java.util.List<Integer> times)
            implements CustomPacketPayload {

        public static final Type<ServerCraftPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "server_craft"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ServerCraftPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.collection(java.util.ArrayList::new, ByteBufCodecs.STRING_UTF8),
                        ServerCraftPayload::recipeIds,
                        ByteBufCodecs.collection(java.util.ArrayList::new, ByteBufCodecs.VAR_INT),
                        ServerCraftPayload::times,
                        ServerCraftPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(ServerCraftPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (!(context.player() instanceof ServerPlayer player)) {
                    return;
                }
                if (payload.recipeIds().isEmpty()) {
                    cn.furina.recipetree.craft.ServerCrafter.cancel(player);
                } else {
                    cn.furina.recipetree.craft.ServerCrafter.submit(player, payload.recipeIds(), payload.times());
                }
            });
        }
    }

    public record ServerCraftResultPayload(int made, boolean done) implements CustomPacketPayload {

        public static final Type<ServerCraftResultPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "server_craft_result"));

        public static final StreamCodec<RegistryFriendlyByteBuf, ServerCraftResultPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.VAR_INT, ServerCraftResultPayload::made,
                        ByteBufCodecs.BOOL, ServerCraftResultPayload::done,
                        ServerCraftResultPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(ServerCraftResultPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> cn.furina.recipetree.craft.ServerCraftStatus.accept(payload.made(), payload.done()));
        }
    }

    /** Client -> server: ask the ME network to craft this item. */
    public record Ae2CraftPayload(String itemId, int amount) implements CustomPacketPayload {

        public static final Type<Ae2CraftPayload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(RecipeTree.MODID, "ae2_craft"));

        public static final StreamCodec<RegistryFriendlyByteBuf, Ae2CraftPayload> STREAM_CODEC =
                StreamCodec.composite(
                        ByteBufCodecs.STRING_UTF8, Ae2CraftPayload::itemId,
                        ByteBufCodecs.VAR_INT, Ae2CraftPayload::amount,
                        Ae2CraftPayload::new);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }

        static void handle(Ae2CraftPayload payload, IPayloadContext context) {
            context.enqueueWork(() -> {
                if (context.player() instanceof ServerPlayer player) {
                    cn.furina.recipetree.compat.Ae2CraftingCompat.request(player, payload.itemId(), payload.amount());
                }
            });
        }
    }
}
