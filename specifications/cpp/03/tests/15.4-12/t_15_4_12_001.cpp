#include <cassert>

void f() throw(int) { }
void (*p)() = f;

int main() {
    p();
    assert(true);
    return 0;
}
