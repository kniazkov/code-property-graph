#include <cassert>

template <class T> void f(T t) { (void)t; }

int main() {
    f<int>(1);
    f<const int>(1);
    assert(true);
    return 0;
}
