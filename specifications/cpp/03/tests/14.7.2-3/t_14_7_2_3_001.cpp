#include <cassert>

template <class T> class Array { public: void mf() { } };
template void Array<int>::mf();

int main() {
    Array<int> a;
    a.mf();
    assert(true);
    return 0;
}
