#include <cassert>

struct Global {
    int value;
};

int main() {
    Global g;
    g.Global::value = 2;
    assert(g.Global::value == 2);
    return 0;
}
