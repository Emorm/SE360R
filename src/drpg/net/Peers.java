package drpg.net;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The other adventurers in the same dungeon, as last reported by the server. Written by the
 * network listener (through the EDT) and read by the painting code, so it uses a concurrent map.
 */
public class Peers {

    private final Map<String, Protocol.Peer> byName = new ConcurrentHashMap<>();

    /** Stores the new position. Returns true if this adventurer was not known before. */
    public boolean update(Protocol.Peer peer) {
        return byName.put(peer.name(), peer) == null;
    }

    public void remove(String name) {
        byName.remove(name);
    }

    public void clear() {
        byName.clear();
    }

    /** The adventurers on the given floor. */
    public List<Protocol.Peer> onFloor(int floor) {
        List<Protocol.Peer> result = new ArrayList<>();
        for (Protocol.Peer p : byName.values()) {
            if (p.floor() == floor) {
                result.add(p);
            }
        }
        return result;
    }

    public int size() {
        return byName.size();
    }
}
