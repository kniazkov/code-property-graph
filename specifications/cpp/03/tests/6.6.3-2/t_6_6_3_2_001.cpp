#include <cassert>

int f() { return 3.9; }
void g() { return; }

int main() {
    assert(f() == 3);
    g();
    return 0;
}
