#include <iostream>

int main() {
    std::istream* p = &std::cin;
    return (p != 0) ? 0 : 1;
}
