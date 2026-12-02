#include <cassert>

int g = 0;
void touch() { g = 1; }
void f() { return touch(); }

int main() {
    f();
    assert(g == 1);
    return 0;
}
