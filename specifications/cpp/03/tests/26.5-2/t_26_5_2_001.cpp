#include <cstdlib>

int main() {
    std::div_t d = std::div(7, 2);
    std::srand(1);
    int r = std::rand();
    return (d.quot == 3 && d.rem == 1 && r >= 0) ? 0 : 1;
}
