#include <streambuf>

struct B : std::streambuf {};

int main() {
    {
        B b;
    }
    return 0;
}
