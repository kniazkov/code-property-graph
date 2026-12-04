#include <cassert>
#include <new>

int main() {
    void* place = ::operator new(sizeof(int));
    int* p = new (place) int(1);
    ::operator delete(p, place);
    assert(true);
    ::operator delete(place);
    return 0;
}
