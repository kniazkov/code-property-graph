#include <cstdlib>

int main() {
    long v = std::abs(-7L);
    std::ldiv_t d = std::div(7L, 3L);
    return (v == 7L && d.quot == 2L) ? 0 : 1;
}
