#include <cassert>

void f() { }
void g() throw() { }

int main() {
    f();
    g();
    assert(true);
    return 0;
}
