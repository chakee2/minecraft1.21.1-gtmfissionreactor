package com.gtmfissionreactor.client;

import com.gtmfissionreactor.block.FissionFuelBlock;
import com.gtmfissionreactor.item.FuelExchangerBehavior;
import com.gtmfissionreactor.registration.ReactorRegistration;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Draws a translucent copy of every fully decayed fuel block near a player holding the fuel exchanger:
 * the block's own model, on top of the world (no depth test), so the fuel is seen through the casing.
 * The block the crosshair is on is drawn enlarged and brightened.
 *
 * Only the vertices are written in the level stage event, like Ender IO's travel anchor highlight: the
 * batch is not ended there. The level renderer flushes the shared buffer at the very end of the level pass;
 * a batch ended inside the event was drawn first and covered by terrain drawn later in the same pass.
 * All overlays therefore share one render type (asking the buffer source for a second non-fixed type
 * would end the first batch at once).
 */
public final class FuelExchangerRenderer {

    /** Unselected blocks: alpha. */
    private static final float ALPHA = 0.4F;
    /** Selected block: alpha, and how far its texture is pulled towards white (the highlight). */
    private static final float ALPHA_SELECTED = 0.6F;
    private static final float WHITEN_SELECTED = 0.5F;
    private static final float SELECTED_SCALE = 1.2F;

    private static final RenderType OVERLAY = RenderType.create(
            "gtmfissionreactor_fuel_overlay",
            DefaultVertexFormat.NEW_ENTITY,
            VertexFormat.Mode.QUADS,
            1536, false, true,
            RenderType.CompositeState.builder()
                    .setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
                    .setTextureState(new RenderStateShard.TextureStateShard(TextureAtlas.LOCATION_BLOCKS, false, false))
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .setCullState(RenderStateShard.CULL)
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setOverlayState(RenderStateShard.OVERLAY)
                    // On top of everything: no depth test, and the level's depth is left alone.
                    .setDepthTestState(RenderStateShard.NO_DEPTH_TEST)
                    .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                    .createCompositeState(false));

    private FuelExchangerRenderer() {}

    public static void init(IEventBus modEventBus) {
        if (FMLEnvironment.dist.isClient()) {
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(FuelExchangerRenderer::onRenderLevelStage);
        }
    }

    private static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        Player player = mc.player;
        if (level == null || player == null) return;
        if (player.getMainHandItem().getItem() != ReactorRegistration.FUEL_EXCHANGER.get()
                && player.getOffhandItem().getItem() != ReactorRegistration.FUEL_EXCHANGER.get()) return;

        BlockPos selected = FuelExchangerBehavior.findTarget(level, player);
        Vec3 eye = player.getEyePosition();
        List<BlockPos> blocks = new ArrayList<>();
        double range = FuelExchangerBehavior.RANGE;
        double rangeSq = range * range;
        // Chunk section by chunk section: a section whose palette has no fuel block is skipped without
        // looking at its blocks, which keeps a 32 block radius cheap.
        for (int chunkX = Mth.floor(eye.x - range) >> 4; chunkX <= Mth.floor(eye.x + range) >> 4; chunkX++) {
            for (int chunkZ = Mth.floor(eye.z - range) >> 4; chunkZ <= Mth.floor(eye.z + range) >> 4; chunkZ++) {
                if (!level.hasChunk(chunkX, chunkZ)) continue;
                LevelChunk chunk = (LevelChunk) level.getChunk(chunkX, chunkZ);
                LevelChunkSection[] sections = chunk.getSections();
                for (int s = 0; s < sections.length; s++) {
                    LevelChunkSection section = sections[s];
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.getBlock() instanceof FissionFuelBlock)) {
                        continue;
                    }
                    for (int x = 0; x < 16; x++) {
                        for (int y = 0; y < 16; y++) {
                            for (int z = 0; z < 16; z++) {
                                if (section.getBlockState(x, y, z).getBlock() instanceof FissionFuelBlock fuel
                                        && fuel.isFullyDecayed()) {
                                    BlockPos pos = new BlockPos(chunkX * 16 + x,
                                            level.getMinBuildHeight() + s * 16 + y, chunkZ * 16 + z);
                                    if (pos.distToCenterSqr(eye) <= rangeSq) blocks.add(pos);
                                }
                            }
                        }
                    }
                }
            }
        }
        if (blocks.isEmpty()) return;

        // Far blocks first, so nearer overlays blend over farther ones; the selected block last.
        blocks.sort(Comparator.comparingDouble(pos -> -pos.distToCenterSqr(eye)));
        blocks.sort(Comparator.comparing(pos -> pos.equals(selected)));

        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        // The event's stack already carries the camera rotation: only the camera offset is needed.
        pose.translate(-camera.x, -camera.y, -camera.z);
        VertexConsumer buffer = mc.renderBuffers().bufferSource().getBuffer(OVERLAY);
        for (BlockPos pos : blocks) {
            boolean isSelected = pos.equals(selected);
            pose.pushPose();
            pose.translate(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (isSelected) pose.scale(SELECTED_SCALE, SELECTED_SCALE, SELECTED_SCALE);
            pose.translate(-0.5, -0.5, -0.5);
            renderBlock(level, pos, pose.last(), buffer,
                    isSelected ? WHITEN_SELECTED : 0.0F, isSelected ? ALPHA_SELECTED : ALPHA);
            pose.popPose();
        }
        pose.popPose();
        // No endBatch here: see the class comment.
    }

    /** The block's baked model, every face, made translucent and (for the selected block) brightened by hand. */
    private static void renderBlock(Level level, BlockPos pos, PoseStack.Pose pose, VertexConsumer buffer,
                                    float whiten, float alpha) {
        BlockState state = level.getBlockState(pos);
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getBlockModel(state);
        List<net.minecraft.client.renderer.block.model.BakedQuad> all =
                new ArrayList<>(model.getQuads(state, null, RandomSource.create()));
        for (Direction side : Direction.values()) {
            all.addAll(model.getQuads(state, side, RandomSource.create()));
        }
        for (net.minecraft.client.renderer.block.model.BakedQuad quad : all) {
            int[] v = quad.getVertices();
            for (int j = 0; j < 4; j++) {
                int o = j * 8;
                int color = v[o + 3];
                float r = (color & 255) / 255F, g = (color >>> 8 & 255) / 255F, b = (color >>> 16 & 255) / 255F;
                r += (1 - r) * whiten;
                g += (1 - g) * whiten;
                b += (1 - b) * whiten;
                int normal = v[o + 7];
                buffer.addVertex(pose, Float.intBitsToFloat(v[o]), Float.intBitsToFloat(v[o + 1]),
                                Float.intBitsToFloat(v[o + 2]))
                        .setColor(r, g, b, alpha)
                        .setUv(Float.intBitsToFloat(v[o + 4]), Float.intBitsToFloat(v[o + 5]))
                        .setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY)
                        .setLight(LightTexture.FULL_BRIGHT)
                        .setNormal(pose, (byte) normal, (byte) (normal >>> 8), (byte) (normal >>> 16));
            }
        }
    }
}
