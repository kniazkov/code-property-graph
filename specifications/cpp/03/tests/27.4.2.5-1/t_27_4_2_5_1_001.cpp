#include <ios>

int main() {
    int a = std::ios_base::xalloc();
    int b = std::ios_base::xalloc();
    return (b == a + 1) ? 0 : 1;
}
