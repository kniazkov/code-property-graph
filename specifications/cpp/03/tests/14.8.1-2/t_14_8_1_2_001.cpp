#include <cassert>

template <class T> int f(T) { return 2; }
double f(int) { return 1.0; }

int main() {
    f<int>(1);
    int (*p)(int) = &f<int>;
    (void)p;
    assert(f(1) == 1);
    assert(f<>(1) == 2);
    return 0;
}
