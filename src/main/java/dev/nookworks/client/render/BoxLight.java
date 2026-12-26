package dev.nookworks.client.render;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.function.Function;

import org.jspecify.annotations.Nullable;

import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.core.Direction;
import net.neoforged.neoforge.client.model.quad.BakedNormals;

/**
 * Which way a model's faces are lit from, where it is not the chunk that draws them. A box of a model may say so
 * ({@code "shade_direction_override": "up"}, as vanilla's plants and torches do), but only the chunk heeds it: a face
 * drawn by a renderer or as an item's is lit by its normal, and a flower in a vase, its planes upright, came out at half to
 * three quarters of a planted one's light (the user, 2026-12-24). Here the way a box asks for is made its faces' normal.
 */
final class BoxLight {
    /** The sides a model keeps its faces by, and none. */
    private static final @Nullable Direction[] SIDES = {null, Direction.DOWN, Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    /** What {@link #kept} made of a part, empty for one that asks nothing; a reload makes new parts, and the old ones go. */
    private static final Map<BlockStateModelPart, Optional<BlockStateModelPart>> KEPT = Collections.synchronizedMap(new WeakHashMap<>());

    private BoxLight() {}

    /** {@code part}, its faces lit from where their boxes ask; the same part if none of them asks. */
    static BlockStateModelPart asAsked(BlockStateModelPart part) {
        QuadCollection lit = lit(part::getQuads);
        return lit == null ? part : new SimpleModelWrapper(lit, part.useAmbientOcclusion(), part.particleMaterial());
    }

    /** The same for faces alone. */
    static QuadCollection asAsked(QuadCollection faces) {
        QuadCollection lit = lit(faces::getQuads);
        return lit == null ? faces : lit;
    }

    /** The faces {@code of} has on each side, lit from where their boxes ask; null if none of them asks. */
    private static @Nullable QuadCollection lit(Function<@Nullable Direction, List<BakedQuad>> of) {
        QuadCollection.Builder faces = new QuadCollection.Builder();
        boolean asked = false;
        for (Direction side : SIDES) {
            for (BakedQuad face : of.apply(side)) {
                Direction from = face.materialInfo().shadeDirectionOverride();
                if (from != null) {
                    asked = true;
                    face = new BakedQuad(face.position0(), face.position1(), face.position2(), face.position3(),
                            face.packedUV0(), face.packedUV1(), face.packedUV2(), face.packedUV3(), face.direction(), face.materialInfo(),
                            BakedNormals.of(BakedNormals.pack(from.getUnitVec3f())), face.bakedColors());
                }
                if (side == null) {
                    faces.addUnculledFace(face);
                } else {
                    faces.addCulledFace(side, face);
                }
            }
        }
        return asked ? faces.build() : null;
    }

    /** The same for a part of a block's model, asked for every frame: made once. */
    static BlockStateModelPart kept(BlockStateModelPart part) {
        return KEPT.computeIfAbsent(part, was -> {
            BlockStateModelPart lit = asAsked(was);
            return lit == was ? Optional.empty() : Optional.of(lit); // never the part itself: the map would hold on to it
        }).orElse(part);
    }
}
