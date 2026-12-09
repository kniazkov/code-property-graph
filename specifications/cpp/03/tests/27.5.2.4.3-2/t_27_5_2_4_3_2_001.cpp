#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    return (b.in_avail() == 0) ? 0 : 1;
}
