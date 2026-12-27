package dev.boron;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/** Overestimate which sections a ray can reach. An unknown neighbor always admits light. */
final class Portals {
    private final Map<Long, Node> cells = new HashMap<>();
    private final ArrayDeque<Node> pending = new ArrayDeque<>();
    private int eyeX, eyeY, eyeZ;
    private boolean changed = true;

    static final class Node {
        final int x, y, z;
        final long paths;
        final Node[] adjacent = new Node[6];
        boolean visible, enqueued;
        int exits, outward;

        Node(SectionMesh mesh) {
            x = mesh.x;
            y = mesh.y;
            z = mesh.z;
            paths = mesh.paths;
        }

        long neighbor(int side) {
            int d = (side & 1) == 0 ? -1 : 1;
            return key(x + (side < 2 ? d : 0), y + (side / 2 == 1 ? d : 0), z + (side >= 4 ? d : 0));
        }
    }

    static long key(int x, int y, int z) {
        return ((long)x & 0x3ffffff) << 38 | ((long)z & 0x3ffffff) << 12 | (y & 4095L);
    }

    Node add(SectionMesh mesh) {
        Node node = new Node(mesh);
        long id = key(node.x,node.y,node.z);
        Node previous = cells.put(id, node);
        if (previous != null) detach(previous);
        for (int i=0; i<6; i++) {
            Node neighbor = cells.get(node.neighbor(i));
            if (neighbor != null) {
                node.adjacent[i] = neighbor;
                neighbor.adjacent[i^1] = node;
            }
        }
        changed = true;
        return node;
    }

    void remove(Node node) {
        if (node != null && cells.remove(key(node.x,node.y,node.z), node)) detach(node);
    }

    private void detach(Node node) {
        for (int i=0; i<6; i++) {
            if (node.adjacent[i] != null) node.adjacent[i].adjacent[i^1] = null;
            node.adjacent[i] = null;
        }
        node.visible = true;
        changed = true;
    }

    private void enter(Node node, int face) {
        node.visible = true; // The entry face itself can be opaque.
        int exits = face < 0 ? 63 : (int)(node.paths >>> (face*6)) & 63;
        exits &= node.outward;
        if ((exits & ~node.exits) == 0) return;
        node.exits |= exits;
        if (!node.enqueued) {
            node.enqueued = true;
            pending.addLast(node);
        }
    }

    private static int direction(int target, int origin) {
        return target < origin-1 ? 1 : target > origin+1 ? 2 : 3;
    }

    void update(int x, int y, int z) {
        if (!changed && x==eyeX && y==eyeY && z==eyeZ) return;
        eyeX=x; eyeY=y; eyeZ=z;
        for (Node node : cells.values()) {
            node.visible = false;
            node.exits = 0;
            // A ray cannot return towards the eye along any axis. Widen the origin by a
            // section so the same visibility also covers the third-person camera.
            node.outward = direction(node.x,x) | direction(node.y,y)<<2 | direction(node.z,z)<<4;
            // Include the nearby third-person camera and views starting inside a block.
            if (Math.abs(node.x-x)<=1 && Math.abs(node.y-y)<=1 && Math.abs(node.z-z)<=1) {
                enter(node,-1);
            } else {
                for (int i=0; i<6; i++) if (node.adjacent[i] == null && (node.outward & 1<<(i^1))!=0) enter(node,i);
            }
        }
        while (!pending.isEmpty()) {
            Node node = pending.removeFirst();
            node.enqueued = false;
            for (int i=0; i<6; i++) {
                if ((node.exits & 1<<i)!=0 && node.adjacent[i]!=null) enter(node.adjacent[i], i^1);
            }
        }
        // Retain one ring around each reachable wall for geometry that extends over a seam.
        for (Node node : cells.values()) if (node.visible) pending.addLast(node);
        while (!pending.isEmpty()) {
            for (Node neighbor : pending.removeFirst().adjacent) if (neighbor!=null) neighbor.visible=true;
        }
        // A pass can see a sliver of the far rim through a rasterization seam.
        // An absent neighbor (including below bedrock) is never evidence of a closed wall.
        for (Node node : cells.values()) if (!node.visible) {
            for (Node neighbor : node.adjacent) if (neighbor==null) {
                node.visible = true;
                break;
            }
        }
        changed = false;
    }

}
