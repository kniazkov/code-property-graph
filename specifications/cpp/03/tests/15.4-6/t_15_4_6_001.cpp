#include <cassert>

struct X { };
struct Y : X { };
void f() throw(X, X, Y) { }

int main() {
    f();
    assert(true);
    return 0;
}
