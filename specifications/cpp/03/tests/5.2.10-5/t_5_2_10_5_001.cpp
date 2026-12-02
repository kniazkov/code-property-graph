#include <cassert>
#include <cstddef>

int main() {
    int value = 1;
    int* pointer = &value;
    std::size_t address = reinterpret_cast<std::size_t>(pointer);
    int* restored = reinterpret_cast<int*>(address);
    assert(restored == pointer);
    return 0;
}
