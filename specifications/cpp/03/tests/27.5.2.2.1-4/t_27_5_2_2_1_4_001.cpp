#include <locale>
#include <streambuf>

struct B : std::streambuf {};

int main() {
    B b;
    return (b.getloc() == std::locale()) ? 0 : 1;
}
