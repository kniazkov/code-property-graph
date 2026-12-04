#include <cassert>

void f() throw(int);
void f() throw(int) { }

int main() {
    f();
    assert(true);
    return 0;
}
