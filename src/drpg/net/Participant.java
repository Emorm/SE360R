package drpg.net;

/** A connected player as the server's game logic sees it: a name and a way to send it a line. */
interface Participant {

    String name();

    void send(String line);
}
