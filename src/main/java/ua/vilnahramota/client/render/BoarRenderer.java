package ua.vilnahramota.client.render;

import net.minecraft.client.model.QuadrupedModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import ua.vilnahramota.VilnaHramota;
import ua.vilnahramota.server.npc.StoryNpc.Boar;

/** Мисливська сцена. Кабан із загривком, довгим рилом та іклами. */
final class BoarRenderer extends MobRenderer<Boar, BoarRenderer.Model> {
    static final ModelLayerLocation LAYER = new ModelLayerLocation(
            ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID, "boar"), "main");
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(VilnaHramota.MOD_ID,
            "textures/entity/boar.png");

    BoarRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new Model(ctx.bakeLayer(LAYER)), .48f);
    }

    @Override public ResourceLocation getTextureLocation(Boar boar) { return TEXTURE; }

    static LayerDefinition layer() {
        var mesh = new MeshDefinition();
        var root = mesh.getRoot();
        root.addOrReplaceChild("body", CubeListBuilder.create()
                .texOffs(0, 0).addBox(-5, -5, -8, 10, 10, 16)
                .texOffs(0, 45).addBox(-3, -7, -8, 6, 2, 10), PartPose.offset(0, 13, 0));
        var head = root.addOrReplaceChild("head", CubeListBuilder.create()
                .texOffs(0, 26).addBox(-4, -4, -6, 8, 8, 7)
                .texOffs(32, 28).addBox(-2.5f, 0, -10, 5, 4, 5), PartPose.offsetAndRotation(0, 13, -7, .17f, 0, 0));
        for (int side : new int[]{-1, 1}) {
            String name = side < 0 ? "right" : "left";
            head.addOrReplaceChild(name + "_ear", CubeListBuilder.create().texOffs(32, 40)
                    .addBox(-1, -3, -1, 2, 4, 1), PartPose.offsetAndRotation(3 * side, -3, -2, -.35f, 0, side * .45f));
            head.addOrReplaceChild(name + "_tusk", CubeListBuilder.create().texOffs(44, 40)
                    .addBox(-.5f, -2.5f, -1, 1, 3, 1), PartPose.offsetAndRotation(2.6f * side, 3, -8, .4f, 0, side * .25f));
            for (boolean front : new boolean[]{false, true}) {
                root.addOrReplaceChild(name + (front ? "_front_leg" : "_hind_leg"),
                        CubeListBuilder.create().texOffs(48, 46).addBox(-1.5f, 0, -1.5f, 3, 7, 3),
                        PartPose.offset(3 * side, 17, front ? -5 : 5));
            }
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    static final class Model extends QuadrupedModel<Boar> {
        Model(ModelPart root) {
            super(root, false, 0, 0, 1, 1, 0);
        }

        @Override
        public void setupAnim(Boar animal, float swing, float amplitude, float age, float yaw, float pitch) {
            super.setupAnim(animal, swing, amplitude, age, yaw, pitch);
            head.xRot += .17f + .08f * amplitude * (float) Math.sin(swing * 1.33);
        }
    }
}
