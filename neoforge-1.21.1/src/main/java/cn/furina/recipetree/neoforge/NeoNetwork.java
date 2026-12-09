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
        registrar.playToClient(AvailabilityResponsePayload.TYPE, AvailabilityResponsePayload.STREAM_CODEC, AvailabilityResponsePayload::handle);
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

    public static void sendAvailabilityRequest(java.util.Set<String> itemIds) {
        if (!itemIds.isEmpty() && net.minecraft.client.Minecraft.getInstance().getConnection() != null) {
            PacketDistributor.sendToServer(new AvailabilityRequestPayload(new java.util.ArrayList<>(itemIds)));
        }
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
}
