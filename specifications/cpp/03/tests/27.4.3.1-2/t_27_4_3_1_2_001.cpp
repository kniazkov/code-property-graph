#include <ios>

int main() {
    std::fpos<int> p(0);
    p.state(3);
    return (p.state() == 3) ? 0 : 1;
}
