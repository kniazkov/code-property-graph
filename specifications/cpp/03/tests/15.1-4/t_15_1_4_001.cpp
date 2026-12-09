struct Track {
    static int alive;
    Track() { ++alive; }
    Track(const Track&) { ++alive; }
    ~Track() { --alive; }
};
int Track::alive = 0;
int main() {
    try { Track t; throw t; }
    catch (Track&) { if (Track::alive < 1) return 1; }
    return (Track::alive == 0) ? 0 : 1;
}
