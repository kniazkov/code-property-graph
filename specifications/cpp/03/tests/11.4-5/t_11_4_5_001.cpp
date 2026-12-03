#include <cassert>

class M {
    friend int f(M*) { return 4; }
};

int main() {
    M m;
    assert(f(&m) == 4);
    return 0;
}
