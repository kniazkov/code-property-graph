#include <cstdlib>

int main() {
    std::srand(123);
    int a = std::rand();
    std::srand(123);
    int b = std::rand();
    return (a == b) ? 0 : 1;
}
