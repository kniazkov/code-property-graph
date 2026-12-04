#include <cassert>

template <class T, T i> void f(double (&)[i]) { }

int main() {
    double v[10];
    f<int>(v);
    assert(true);
    return 0;
}
