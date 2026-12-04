#include <cassert>

template <class T> void f(void (*)(T, int)) { }
void g(char, int) { }

int main() {
    f(&g);
    assert(true);
    return 0;
}
