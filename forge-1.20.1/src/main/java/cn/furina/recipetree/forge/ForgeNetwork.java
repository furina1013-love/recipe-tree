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
        READY = true;
    }

    public static SimpleChannel channel() {
        return channel;
    }

    public static void sendTakeRequest(String itemId, int count) {
        if (READY && channel != null) {
            channel.sendToServer(new TakeRequest(itemId, Math.max(1, count)));
        }
    }

    public record TakeRequest(String itemId, int count) {

        void encode(FriendlyByteBuf buffer) {
            buffer.writeUtf(itemId);
            buffer.writeVarInt(count);
        }

        static TakeRequest decode(FriendlyByteBuf buffer) {
            return new TakeRequest(buffer.readUtf(), buffer.readVarInt());
        }

        static void handle(TakeRequest request, Supplier<NetworkEvent.Context> supplier) {
            NetworkEvent.Context context = supplier.get();
            context.enqueueWork(() -> {
                ServerPlayer player = context.getSender();
                if (player != null) {
                    ServerExtraction.take(player, request.itemId, request.count);
                }
            });
            context.setPacketHandled(true);
        }
    }
}
