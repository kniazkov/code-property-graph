#include <cstddef>

void accept(std::size_t) {}

int main() {
    std::size_t size = sizeof(int);
    accept(size);
    accept(sizeof(double));
    return 0;
}
