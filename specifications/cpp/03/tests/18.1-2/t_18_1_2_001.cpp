#include <cstddef>

int main() {
    std::ptrdiff_t difference = 0;
    std::size_t size = sizeof(int);
    return difference == 0 && size > 0 ? 0 : 1;
}
