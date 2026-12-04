#include <cassert>

int destroyed = 0;
struct M { ~M() { ++destroyed; } };
struct C {
    M m;
    C() try { throw 1; } catch (...) { assert(destroyed == 1); }
};

int main() {
    try { C c; } catch (int) { }
    assert(destroyed == 1);
    return 0;
}
