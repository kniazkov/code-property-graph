#include <cmath>

int main() {
    float a = std::sin(0.0f);
    long double b = std::cos(0.0L);
    float c = std::pow(2.0f, 3);
    return (a == 0.0f && b == 1.0L && c == 8.0f) ? 0 : 1;
}
