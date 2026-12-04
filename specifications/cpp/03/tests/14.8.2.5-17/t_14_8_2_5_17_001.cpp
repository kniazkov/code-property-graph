#include <cassert>

template <class T> void f(T = 5) { (void)0; }

int main() {
    f(1);
    f<int>();
    assert(true);
    return 0;
}
