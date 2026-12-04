#include <cassert>

template <class T> void f(T) { }
struct Complex { Complex(double) { } };

int main() {
    f<Complex>(1);
    assert(true);
    return 0;
}
