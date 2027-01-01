package cn.furina.recipetree.forge;

import cn.furina.recipetree.RecipeTree;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.function.Supplier;

/** Client -> server request: pull items out of nearby containers (shared by the take button and tree clicks). */
public final class ForgeNetwork {

    private static final String VERSION = "1";
    public static boolean READY;
    private static SimpleChannel channel;

    private ForgeNetwork() {
    }

    public static void init() {
        channel = NetworkRegistry.ChannelBuilder
                .named(new ResourceLocation(RecipeTree.MODID, "main"))
                .networkProtocolVersion(() -> VERSION)
                .clientAcceptedVersions(VERSION::equals)
                .serverAcceptedVersions(VERSION::equals)
                .simpleChannel();
        channel.messageBuilder(TakeRequest.class, 0)
                .encoder(TakeRequest::encode)
                .decoder(TakeRequest::decode)
                .consumerMainThread(TakeRequest::handle)
                .add();
        channel.messageBuilder(AvailabilityRequest.class, 1)
                .encoder(AvailabilityRequest::encode)
                .decoder(AvailabilityRequest::decode)
                .consumerMainThread(AvailabilityRequest::handle)
                .add();
        channel.messageBuilder(AvailabilityResponse.class, 2)
                .encoder(AvailabilityResponse::encode)
                .decoder(AvailabilityResponse::decode)
                .consumerMainThread(AvailabilityResponse::handle)
                .add();
        channel.messageBuilder(ServerCraftRequest.class, 3)
                .encoder(ServerCraftRequest::encode)
                .decoder(ServerCraftRequest::decode)
                .consumerMainThread(ServerCraftRequest::handle)
                .add();
        channel.messageBuilder(ServerCraftResult.class, 4)
                .encoder(ServerCraftResult::encode)
                .decoder(ServerCraftResult::decode)
                .consumerMainThread(ServerCraftResult::handle)
                .add();
        channel.messageBuilder(Ae2Craft.class, 5)
                .encoder(Ae2Craft::encode)
                .decoder(Ae2Craft::decode)
                .consumerMainThread(Ae2Craft::handle)
                .add();
        READY = true;
    }

    public static SimpleChannel channel() {
        return channel;
    }

    public static boolean sendServerCraft(java.util.List<String> recipeIds, java.util.List<Integer> times) {
        if (!READY || channel == null || recipeIds.isEmpty()) {
            return false;
        }
        channel.sendToServer(new ServerCraftRequest(new java.util.ArrayList<>(recipeIds),
                new java.util.ArrayList<>(times)));
        return true;
    }

    /** Server -> client: progress of the server-side craft job. */
    public static void sendServerCraftResult(ServerPlayer player, int made, boolean done) {
        if (READY && channel != null) {
            channel.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                    new ServerCraftResult(made, done));
        }
    }

    /** Client -> server: stop the running server-side craft job. */
    public static void cancelServerCraft() {
        if (READY && channel != null) {
            channel.sendToServer(new ServerCraftRequest(new java.util.ArrayList<>(), new java.util.ArrayList<>()));
        }
    }

    public static void sendAvailabilityRequest(java.util.Set<String> itemIds) {
        if (READY && channel != null && !itemIds.isEmpty()) {
            channel.sendToServer(new AvailabilityRequest(new java.util.ArrayList<>(itemIds)));
        }
    }

    public static void sendAvailabilityResponse(ServerPlayer player, java.util.Map<String, Integer> counts) {
        if (READY && channel != null) {
            channel.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> player),
                    new AvailabilityResponse(new java.util.HashMap<>(counts)));
        }
    }

    public static boolean sendAe2Craft(String itemId, int amount) {
        if (!READY || channel == null || itemId == null || itemId.isEmpty() || amount <= 0) {
            return false;
        }
        channel.sendToServer(new Ae2Craft(itemId, Math.min(amount, 1_000_000)));
        return true;
    }

    public static void sendTakeRequest(String itemId, int count) {
        sendTakeRequest(java.util.Map.of(itemId, Math.max(1, count)));
    }

    public static void sendTakeRequest(java.util.Map<String, Integer> items) {
        if (READY && channel != null && !items.isEmpty()) {
            channel.sendToServer(new TakeRequest(new java.util.HashMap<>(items)));
        }
    }

    public record TakeRequest(java.util.Map<String, Integer> items) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(items.size());
            items.forEach((id, count) -> {
                buffer.writeUtf(id);
                buffer.writeVarInt(count);
            });
        }

        static TakeRequest decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            java.util.Map<String, Integer> map = new java.util.HashMap<>();
            for (int i = 0; i < size; i++) {
                map.put(buffer.readUtf(), buffer.readVarInt());
            }
            return new TakeRequest(map);
        }

        static void handle(TakeRequest request, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) {
                    ServerExtraction.takeAll(player, request.items());
                }
            });
            context.setPacketHandled(true);
        }
    }

    /** Client -> server: which items do you have around me? */
    public record AvailabilityRequest(java.util.List<String> ids) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(ids.size());
            for (String id : ids) {
                buffer.writeUtf(id);
            }
        }

        static AvailabilityRequest decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            java.util.List<String> list = new java.util.ArrayList<>();
            for (int i = 0; i < size; i++) {
                list.add(buffer.readUtf());
            }
            return new AvailabilityRequest(list);
        }

        static void handle(AvailabilityRequest request, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) {
                    sendAvailabilityResponse(player, ServerExtraction.count(player, request.ids()));
                }
            });
            context.setPacketHandled(true);
        }
    }

    /** Server -> client: how many of each item exist in nearby storage. */
    public record AvailabilityResponse(java.util.Map<String, Integer> counts) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(counts.size());
            counts.forEach((id, count) -> {
                buffer.writeUtf(id);
                buffer.writeVarInt(count);
            });
        }

        static AvailabilityResponse decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            java.util.Map<String, Integer> map = new java.util.HashMap<>();
            for (int i = 0; i < size; i++) {
                map.put(buffer.readUtf(), buffer.readVarInt());
            }
            return new AvailabilityResponse(map);
        }

        static void handle(AvailabilityResponse response, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> cn.furina.recipetree.craft.Availability.accept(response.counts()));
            context.setPacketHandled(true);
        }
    }

    /** Client -> server: craft these recipes directly. */
    public record ServerCraftRequest(java.util.List<String> recipeIds, java.util.List<Integer> times) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(recipeIds.size());
            for (int i = 0; i < recipeIds.size(); i++) {
                buffer.writeUtf(recipeIds.get(i));
                buffer.writeVarInt(times.size() > i ? times.get(i) : 1);
            }
        }

        static ServerCraftRequest decode(FriendlyByteBuf buffer) {
            int size = buffer.readVarInt();
            java.util.List<String> ids = new java.util.ArrayList<>();
            java.util.List<Integer> counts = new java.util.ArrayList<>();
            for (int i = 0; i < size; i++) {
                ids.add(buffer.readUtf());
                counts.add(buffer.readVarInt());
            }
            return new ServerCraftRequest(ids, counts);
        }

        static void handle(ServerCraftRequest request, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player == null) {
                    return;
                }
                if (request.recipeIds().isEmpty()) {
                    cn.furina.recipetree.craft.ServerCrafter.cancel(player);
                } else {
                    cn.furina.recipetree.craft.ServerCrafter.submit(player, request.recipeIds(), request.times());
                }
            });
            context.setPacketHandled(true);
        }
    }

    /** Server -> client: how many items the server crafted for us. */
    public record ServerCraftResult(int made, boolean done) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeVarInt(made);
            buffer.writeBoolean(done);
        }

        static ServerCraftResult decode(FriendlyByteBuf buffer) {
            return new ServerCraftResult(buffer.readVarInt(), buffer.readBoolean());
        }

        static void handle(ServerCraftResult result, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> cn.furina.recipetree.craft.ServerCraftStatus.accept(result.made(), result.done()));
            context.setPacketHandled(true);
        }
    }

    /** Client -> server: ask the ME network to craft this item. */
    public record Ae2Craft(String itemId, int amount) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(itemId);
            buffer.writeVarInt(amount);
        }

        static Ae2Craft decode(FriendlyByteBuf buffer) {
            return new Ae2Craft(buffer.readUtf(), buffer.readVarInt());
        }

        static void handle(Ae2Craft request, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) {
                    cn.furina.recipetree.compat.Ae2CraftingCompat.request(player, request.itemId(), request.amount());
                }
            });
            context.setPacketHandled(true);
        }
    }
}
