#include <iostream>

int main() {
    std::ostream* first = &std::cout;
    std::cout << "";
    std::ostream* second = &std::cout;
    return (first == second) ? 0 : 1;
}
