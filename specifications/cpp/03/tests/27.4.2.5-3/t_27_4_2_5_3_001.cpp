#include <iostream>

int main() {
    std::cout.iword(1) = 7;
    return (std::cout.iword(1) == 7) ? 0 : 1;
}
