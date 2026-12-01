#include <cstddef>

int main() {
    std::size_t size = sizeof(int);
    return size > 0 ? 0 : 1;
}
