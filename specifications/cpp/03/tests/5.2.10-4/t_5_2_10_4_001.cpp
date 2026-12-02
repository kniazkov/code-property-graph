#include <cassert>
#include <cstddef>

int main() {
    int value = 1;
    int* pointer = &value;
    std::size_t address = reinterpret_cast<std::size_t>(pointer);
    assert(address != 0);
    return 0;
}
