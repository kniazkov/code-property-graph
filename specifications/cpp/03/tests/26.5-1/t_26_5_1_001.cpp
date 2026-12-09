#include <cmath>
#include <cstdlib>

int main() {
    double s = std::sqrt(4.0);
    int a = std::abs(-3);
    return (s == 2.0 && a == 3) ? 0 : 1;
}
