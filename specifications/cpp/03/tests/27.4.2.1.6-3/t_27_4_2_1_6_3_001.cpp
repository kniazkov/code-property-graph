#include <iostream>

int main() {
    std::ios_base::Init a;
    {
        std::ios_base::Init b;
        std::cout << "";
    }
    std::cout << "";
    return 0;
}
