#include <cassert>

struct E {
    int v;
    E() : v(1) { }
};

int main() {
    try { throw E(); } catch (E& e) { assert(e.v == 1); }
    return 0;
}
