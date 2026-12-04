#include <cassert>

void f() throw(int) { }
void (*fp)() throw(int) = f;

int main() {
    fp();
    assert(true);
    return 0;
}
