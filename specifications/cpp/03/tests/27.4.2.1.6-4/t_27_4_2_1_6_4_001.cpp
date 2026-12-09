#include <iostream>

int main() {
    {
        std::ios_base::Init init;
        std::cout << "x";
    }
    return 0;
}
