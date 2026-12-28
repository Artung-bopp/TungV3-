package it.patternmod;

import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/** Scava un'area a serpentina, a strati alti 2 blocchi, guardando la posizione vera del giocatore. */
public class Miner {
    private static BlockPos origin;
    private static Direction forward, right;
    private static int length, width, row;
    private static boolean changingRow, descending;
    private static int layersLeft;

    static boolean active() { return origin != null; }

    static void start(MinecraftClient client, int l, int w, int layers) {
        ClientPlayerEntity p = client.player;
        origin = p.getBlockPos();
        forward = Direction.fromHorizontalDegrees(p.getYaw());
        right = forward.rotateYClockwise();
        length = l;
        width = w;
        row = 0;
        changingRow = false;
        descending = false;
        layersLeft = layers;
        message(client, "Scavo " + l + "x" + w + " avviato (K per fermare)");
    }

    static void stop(MinecraftClient client, String text) {
        if (origin == null) return;
        origin = null;
        release(client);
        if (text != null) message(client, text);
    }

    static void tick(MinecraftClient client) {
        if (origin == null) return;
        ClientPlayerEntity p = client.player;
        if (p == null || client.world == null) { stop(client, null); return; }
        if (p.hurtTime > 0 || !p.isAlive()) { stop(client, "Fermato: hai subito danni!"); return; }
        release(client);
        if (client.currentScreen != null) return;
        if (descending) { descend(client, p); return; }

        int along = (row % 2 == 0) == !changingRow ? length - 1 : 0;
        int side = changingRow ? row + 1 : row;
        BlockPos target = origin.offset(forward, along).offset(right, side);
        BlockPos here = p.getBlockPos();

        double dx = target.getX() + 0.5 - p.getX();
        double dz = target.getZ() + 0.5 - p.getZ();
        if (Math.abs(dx) < 0.15 && Math.abs(dz) < 0.15) {
            if (changingRow) {
                row++;
                changingRow = false;
            } else if (row + 1 >= width) {
                if (--layersLeft <= 0) stop(client, "Finito!");
                else descending = true;
            } else {
                changingRow = true;
            }
            return;
        }

        // Prossimo blocco sul percorso
        BlockPos next = here;
        if (here.getX() != target.getX()) next = here.add(Integer.signum(target.getX() - here.getX()), 0, 0);
        else if (here.getZ() != target.getZ()) next = here.add(0, 0, Integer.signum(target.getZ() - here.getZ()));

        for (BlockPos pos : new BlockPos[]{next, next.up()}) {
            if (fluidNear(client, pos)) { stop(client, "Fermato: acqua o lava vicina!"); return; }
        }
        if (solid(client, next.down()) == false) { stop(client, "Fermato: davanti c'è un vuoto!"); return; }

        for (BlockPos pos : new BlockPos[]{next.up(), next}) {
            if (!solid(client, pos)) continue;
            BlockState state = client.world.getBlockState(pos);
            if (state.getHardness(client.world, pos) < 0) { stop(client, "Fermato: blocco indistruttibile"); return; }
            look(p, Vec3d.ofCenter(pos));
            client.options.attackKey.setPressed(true);
            return;
        }

        look(p, new Vec3d(next.getX() + 0.5, p.getEyeY() - 0.5, next.getZ() + 0.5));
        client.options.forwardKey.setPressed(true);
        // Vicino al punto di arrivo cammina piano per non superarlo
        client.options.sneakKey.setPressed(Math.hypot(dx, dz) < 0.8);
    }

    /** Scava i 2 blocchi sotto i piedi e riparte con lo strato successivo. */
    private static void descend(MinecraftClient client, ClientPlayerEntity p) {
        if (!p.isOnGround()) return;
        BlockPos here = p.getBlockPos();
        if (here.getY() <= origin.getY() - 2) {
            // Riparte dall'angolo in cui si trova, percorrendo l'area al contrario
            if (width % 2 == 1) forward = forward.getOpposite();
            right = right.getOpposite();
            origin = here;
            row = 0;
            descending = false;
            return;
        }
        BlockPos below = here.down();
        if (!solid(client, below)) return;
        if (fluidNear(client, below)) { stop(client, "Fermato: acqua o lava sotto!"); return; }
        if (!solid(client, below.down())) { stop(client, "Fermato: c'è un vuoto sotto!"); return; }
        if (client.world.getBlockState(below).getHardness(client.world, below) < 0) {
            stop(client, "Fermato: blocco indistruttibile");
            return;
        }
        look(p, Vec3d.ofCenter(below));
        client.options.attackKey.setPressed(true);
    }

    private static boolean solid(MinecraftClient client, BlockPos pos) {
        return !client.world.getBlockState(pos).getCollisionShape(client.world, pos).isEmpty();
    }

    private static boolean fluidNear(MinecraftClient client, BlockPos pos) {
        if (!client.world.getBlockState(pos).getFluidState().isEmpty()) return true;
        for (Direction d : Direction.values()) {
            if (!client.world.getBlockState(pos.offset(d)).getFluidState().isEmpty()) return true;
        }
        return false;
    }

    private static void look(ClientPlayerEntity p, Vec3d point) {
        Vec3d v = point.subtract(p.getEyePos());
        p.setYaw((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
        p.setPitch((float) -Math.toDegrees(Math.atan2(v.y, Math.hypot(v.x, v.z))));
    }

    private static void release(MinecraftClient client) {
        client.options.forwardKey.setPressed(false);
        client.options.attackKey.setPressed(false);
        client.options.sneakKey.setPressed(false);
    }

    private static void message(MinecraftClient client, String text) {
        if (client.player != null) client.player.sendMessage(Text.literal("[Tung] " + text), false);
    }
}
