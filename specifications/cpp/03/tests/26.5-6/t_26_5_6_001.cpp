#include <cmath>

int main() {
    float f = std::sqrt(9.0f);
    long double g = std::sqrt(16.0L);
    return (f == 3.0f && g == 4.0L) ? 0 : 1;
}
