#include <cassert>

extern "C" { extern "C++" int f() { return 5; } }

int main() {
    assert(f() == 5);
    return 0;
}
