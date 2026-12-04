#include <cassert>

void f() throw(int) { }
void g() throw() { f(); }

int main() {
    g();
    assert(true);
    return 0;
}
