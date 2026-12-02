#include <cassert>

struct Host {
    static int seed;
    friend int peek(Host) { return seed; }
};

int Host::seed = 7;

int main() {
    Host h;
    assert(peek(h) == 7);
    return 0;
}
