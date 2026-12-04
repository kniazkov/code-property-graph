#include <cassert>

void f() { throw; }

int main() {
    assert(true);
    return 0;
}
