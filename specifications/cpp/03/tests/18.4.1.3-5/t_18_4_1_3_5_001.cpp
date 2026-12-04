#include <cassert>
#include <new>

int main() {
    void* place = ::operator new(sizeof(int) * 2);
    int* p = new (place) int[2];
    assert(static_cast<void*>(p) == place);
    ::operator delete(place);
    return 0;
}
