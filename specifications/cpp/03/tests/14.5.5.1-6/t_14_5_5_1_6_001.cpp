#include <cassert>

template <int I, int J> void f(int (&)[I + J]) { }
template <int K, int L> void f(int (&)[K + L]);

int main() {
    int a[3];
    f<1, 2>(a);
    assert(true);
    return 0;
}
