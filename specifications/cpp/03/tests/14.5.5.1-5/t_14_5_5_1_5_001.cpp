#include <cassert>

template <int I, int J> void f(int (&)[I + J]) { }

int main() {
    int a[3];
    f<1, 2>(a);
    assert(true);
    return 0;
}
