package ua.vilnahramota.server.world;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.EntityMobGriefingEvent;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import ua.vilnahramota.server.story.StoryService;

import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** TECH_SPEC 6.1. Креатив для будівельника. Виживання перевіряємо і для оператора. */
public final class ZoneProtection {
    private static final Map<Player, Long> NEXT_NOTICE = new WeakHashMap<>();

    private ZoneProtection() {}

    /**
     * Чи може гравець у виживанні будувати тут (6.1): ліс, місце поза зонами, своя ділянка без фасаду,
     * дозволене місце в місті. Тут же за сюжетну ніч ростуть рослини (Б15, NightGrowth).
     */
    static boolean buildable(ServerLevel level, BlockPos pos) {
        Zone zone = ZoneService.at(pos);
        if (zone == null || zone.type() == Zone.Type.WILD) return true;
        Set<String> flags = zone.type() == Zone.Type.PLOT ? StoryService.getState(level).flags() : Set.of();
        return zone.canBuild(pos, flags, ZoneService.matches(zone.editable(), pos));
    }

    private static boolean protectedAt(BlockPos pos) {
        Zone zone = ZoneService.at(pos);
        return zone != null && zone.type() != Zone.Type.WILD;
    }

    private static void warn(Entity entity, String key) {
        if (entity instanceof Player player) {
            long now = player.level().getGameTime();
            if (now >= NEXT_NOTICE.getOrDefault(player, 0L)) {
                player.displayClientMessage(Component.translatable(key), true);
                NEXT_NOTICE.put(player, now + 10 * 20);
            }
        }
    }

    private static boolean denied(ServerLevel level, BlockPos pos, Entity entity, BlockState placed) {
        if (entity instanceof Player player && player.isCreative()) return false;
        Zone zone = ZoneService.at(pos);
        if (zone == null || zone.type() == Zone.Type.WILD) return false;
        if (placed != null && (placed.is(BlockTags.FIRE) || placed.is(Blocks.TNT)
                || placed.is(Blocks.LAVA) || placed.is(Blocks.WATER))) {
            warn(entity, "vg.protect.danger");
            return true;
        }
        Set<String> flags = zone.type() == Zone.Type.PLOT ? StoryService.getState(level).flags() : Set.of();
        if (entity instanceof Player && zone.canBuild(pos, flags, ZoneService.matches(zone.editable(), pos))) return false;
        warn(entity, switch (zone.type()) {
            case PLOT -> zone.owned(flags) ? "vg.protect.shell" : "vg.protect.plot";
            case QUEST -> "vg.protect.quest";
            default -> "vg.protect.city";
        });
        return true;
    }

    @SubscribeEvent
    public static void breakBlock(BlockEvent.BreakEvent event) {
        if (ZoneService.isStoryWorld(event.getLevel())
                && denied((ServerLevel) event.getLevel(), event.getPos(), event.getPlayer(), null)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void place(BlockEvent.EntityPlaceEvent event) {
        if (!ZoneService.isStoryWorld(event.getLevel())) return;
        var level = (ServerLevel) event.getLevel();
        if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
            for (var snapshot : multi.getReplacedBlockSnapshots()) {
                if (denied(level, snapshot.getPos(), event.getEntity(), snapshot.getCurrentState())) {
                    event.setCanceled(true);
                    return;
                }
            }
        } else if (denied(level, event.getPos(), event.getEntity(), event.getPlacedBlock())) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void tool(BlockEvent.BlockToolModificationEvent event) {
        if (!ZoneService.isStoryWorld(event.getLevel())) return;
        if (event.getPlayer() != null && event.getPlayer().isCreative()) return;
        if (event.getItemAbility() == ItemAbilities.FIRESTARTER_LIGHT && protectedAt(event.getPos())) {
            event.setCanceled(true);
            warn(event.getPlayer(), "vg.protect.danger");
        } else if (denied((ServerLevel) event.getLevel(), event.getPos(), event.getPlayer(), null)) {
            event.setCanceled(true);
        }
    }

    private static boolean locked(ServerLevel level, BlockPos pos) {
        Zone zone = ZoneService.at(pos);
        if (zone == null || zone.type() == Zone.Type.WILD || ZoneService.matches(zone.chests(), pos)) return false;
        return zone.type() != Zone.Type.PLOT || !zone.owned(StoryService.getState(level).flags());
    }

    @SubscribeEvent
    public static void interact(PlayerInteractEvent.RightClickBlock event) {
        if (!ZoneService.isStoryWorld(event.getLevel()) || event.getEntity().isCreative()) return;
        var level = (ServerLevel) event.getLevel();
        var pos = event.getPos();
        var state = level.getBlockState(pos);
        var stack = event.getItemStack();
        if (state.getBlock() instanceof AbstractChestBlock<?>) {
            boolean paired = state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE;
            if (!locked(level, pos) && !(paired && locked(level, pos.relative(ChestBlock.getConnectedDirection(state))))) return;
            warn(event.getEntity(), "vg.protect.chest");
        } else if ((stack.getItem() instanceof BucketItem || stack.is(Items.POWDER_SNOW_BUCKET)
                || stack.canPerformAction(ItemAbilities.FIRESTARTER_LIGHT))
                && (protectedAt(pos) || protectedAt(pos.relative(event.getHitVec().getDirection())))) {
            warn(event.getEntity(), "vg.protect.danger");
        } else {
            return; // Двері, кнопки та звичайне використання блоків.
        }
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.FAIL);
    }

    /** BucketItem.use виконує власне трасування, зокрема при заборі води. */
    @SubscribeEvent
    public static void bucket(PlayerInteractEvent.RightClickItem event) {
        if (!ZoneService.isStoryWorld(event.getLevel()) || event.getEntity().isCreative()
                || !(event.getItemStack().getItem() instanceof BucketItem)) return;
        boolean empty = event.getItemStack().is(Items.BUCKET);
        var hit = Item.getPlayerPOVHitResult(event.getLevel(), event.getEntity(),
                empty ? ClipContext.Fluid.SOURCE_ONLY : ClipContext.Fluid.NONE);
        if (hit.getType() != HitResult.Type.BLOCK) return;
        var pos = hit.getBlockPos();
        if (protectedAt(pos) || (!empty && protectedAt(pos.relative(hit.getDirection())))) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.FAIL);
            warn(event.getEntity(), "vg.protect.danger");
        }
    }

    @SubscribeEvent
    public static void fluid(BlockEvent.FluidPlaceBlockEvent event) {
        if (ZoneService.isStoryWorld(event.getLevel()) && protectedAt(event.getPos())) {
            // У NeoForge 21.1 fireFluidPlaceBlockEvent повертає getNewState() навіть після скасування.
            event.setNewState(event.getOriginalState());
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void fire(BlockEvent.NeighborNotifyEvent event) {
        if (ZoneService.isStoryWorld(event.getLevel()) && event.getState().is(BlockTags.FIRE)
                && protectedAt(event.getPos())) {
            event.getLevel().removeBlock(event.getPos(), false);
        }
    }

    @SubscribeEvent
    public static void trample(BlockEvent.FarmlandTrampleEvent event) {
        if (ZoneService.isStoryWorld(event.getLevel()) && protectedAt(event.getPos())) {
            event.setCanceled(true);
            warn(event.getEntity(), "vg.protect.farm");
        }
    }

    @SubscribeEvent
    public static void explosion(ExplosionEvent.Start event) {
        if (ZoneService.isStoryWorld(event.getLevel()) && protectedAt(BlockPos.containing(event.getExplosion().center()))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void detonate(ExplosionEvent.Detonate event) {
        if (!ZoneService.isStoryWorld(event.getLevel())) return;
        event.getAffectedBlocks().removeIf(ZoneProtection::protectedAt);
        event.getAffectedEntities().removeIf(entity -> protectedAt(entity.blockPosition()));
    }

    @SubscribeEvent
    public static void piston(PistonEvent.Pre event) {
        if (!ZoneService.isStoryWorld(event.getLevel())) return;
        if (protectedAt(event.getPos()) || protectedAt(event.getFaceOffsetPos())) {
            event.setCanceled(true);
            return;
        }
        var resolver = event.getStructureHelper();
        if (resolver == null || !resolver.resolve()) return;
        if (resolver.getToDestroy().stream().anyMatch(ZoneProtection::protectedAt)
                || resolver.getToPush().stream().anyMatch(p -> protectedAt(p) || protectedAt(p.relative(resolver.getPushDirection())))) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void grief(EntityMobGriefingEvent event) {
        if (ZoneService.isStoryWorld(event.getEntity().level()) && protectedAt(event.getEntity().blockPosition())) {
            event.setCanGrief(false);
        }
    }

    @SubscribeEvent
    public static void spawn(FinalizeSpawnEvent event) {
        if (ZoneService.isStoryWorld(event.getLevel()) && event.getEntity().getType().getCategory() == MobCategory.MONSTER
                && protectedAt(BlockPos.containing(event.getX(), event.getY(), event.getZ()))) {
            event.setSpawnCancelled(true);
        }
    }
}
