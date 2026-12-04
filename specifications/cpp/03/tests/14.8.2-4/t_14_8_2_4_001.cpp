#include <cassert>

template <class T> void f(T t = 0) { (void)t; }

int main() {
    f(1);
    f<int>();
    assert(true);
    return 0;
}
