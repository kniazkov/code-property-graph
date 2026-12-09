#include <ios>

int main() {
    std::streamoff off = 0;
    std::streamoff next = off + 1;
    return (next > off) ? 0 : 1;
}
