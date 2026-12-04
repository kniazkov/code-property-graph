#include <cassert>

struct E {
    ~E() { }
};

int main() {
    try { throw E(); } catch (E) { assert(true); }
    return 0;
}
