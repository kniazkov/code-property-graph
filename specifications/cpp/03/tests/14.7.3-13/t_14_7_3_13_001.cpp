#include <cassert>

template <class T> void f(T) { }
void f(int) { }

int main() {
    f(1);
    assert(true);
    return 0;
}
