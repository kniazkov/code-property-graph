#include <cassert>

extern "C" int f();
int f() { return 6; }

int main() {
    assert(f() == 6);
    return 0;
}
