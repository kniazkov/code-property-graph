#include <cassert>

void g() throw(int) { }
void (*pf)() throw(int) = g;

int main() {
    pf();
    assert(true);
    return 0;
}
