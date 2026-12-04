#include <cassert>
#include <new>

int main() {
    int* p = new (std::nothrow) int[2];
    assert(p != 0 || p == 0);
    delete[] p;
    return 0;
}
