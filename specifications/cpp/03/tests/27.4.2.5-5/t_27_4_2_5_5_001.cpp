#include <iostream>

int main() {
    std::cout.pword(1) = 0;
    return (std::cout.pword(1) == 0) ? 0 : 1;
}
