#include <cassert>

struct C {
    C() try { throw 1; } catch (...) { }
};

int main() {
    bool caught = false;
    try { C c; } catch (int) { caught = true; }
    assert(caught);
    return 0;
}
