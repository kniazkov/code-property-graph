#include <ios>

int main() {
    std::streampos p(0);
    std::streamoff o = p;
    return (o == 0) ? 0 : 1;
}
