#include <cassert>

extern "C" { int f() { return 2; } }

int main() {
    assert(f() == 2);
    return 0;
}
