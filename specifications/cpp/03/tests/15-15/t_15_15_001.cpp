#include <cassert>

struct C {
    C() try { } catch (...) { }
};

int main() {
    C c;
    assert(true);
    return 0;
}
