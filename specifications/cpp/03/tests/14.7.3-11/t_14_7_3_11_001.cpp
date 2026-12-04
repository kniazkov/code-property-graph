#include <cassert>

template <class T> class Array { };
template <class T> void sort(Array<T>&) { }
template <> void sort(Array<int>&) { }

int main() {
    Array<int> a;
    sort(a);
    assert(true);
    return 0;
}
