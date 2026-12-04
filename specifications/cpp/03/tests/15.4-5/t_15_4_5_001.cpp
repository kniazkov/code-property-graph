#include <cassert>

struct X { int a; };
void f() throw(X) { }

int main() {
    f();
    assert(true);
    return 0;
}
