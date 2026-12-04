#include <cassert>
#include <new>

int main() {
    int* p = new (std::nothrow) int[3];
    assert(p != 0);
    delete[] p;
    return 0;
}
