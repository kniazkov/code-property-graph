#include <cassert>
#include <new>

int main() {
    void* place = ::operator new(sizeof(int) * 2);
    int* p = new (place) int[2];
    ::operator delete[](p, place);
    assert(true);
    ::operator delete(place);
    return 0;
}
