#include <cstdlib>

int main() {
    long a = std::abs(-5L);
    std::ldiv_t d = std::div(9L, 2L);
    return (a == 5L && d.quot == 4L && d.rem == 1L) ? 0 : 1;
}
