#include <cassert>
#include <cstddef>

int main() {
    int data[3];
    int* first = data;
    int* last = data + 2;
    std::ptrdiff_t distance = last - first;
    assert(distance == 2);
    return 0;
}
