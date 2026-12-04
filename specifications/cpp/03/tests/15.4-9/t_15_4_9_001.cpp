#include <cassert>

void f() throw() { }

int main() {
    f();
    assert(true);
    return 0;
}
