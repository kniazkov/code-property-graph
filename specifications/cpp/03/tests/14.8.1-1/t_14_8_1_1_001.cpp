#include <cassert>

template <class T> void sort(T&) { }

int main() {
    int i = 0;
    sort<int>(i);
    assert(true);
    return 0;
}
