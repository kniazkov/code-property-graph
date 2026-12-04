#include <cassert>

int copies = 0;
int dtors = 0;
struct E {
    E() { }
    E(const E&) { ++copies; }
    ~E() { ++dtors; }
};

int main() {
    try { throw E(); } catch (E) { assert(true); }
    assert(copies >= 1);
    assert(dtors >= 1);
    return 0;
}
