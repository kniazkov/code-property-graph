#include <cassert>

template <class T> void f(T) { }
void f(int) { }

int main() {
    void (*p)(int) = &f;
    (void)p;
    assert(true);
    return 0;
}
