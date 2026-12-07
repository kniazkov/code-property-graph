#include <cassert>
#include <locale>

struct my_facet : std::locale::facet {
    static std::locale::id id;
    explicit my_facet(size_t refs = 0) : std::locale::facet(refs) {}
};

std::locale::id my_facet::id;

int main() {
    std::locale loc(std::locale::classic(), new my_facet);
    assert(std::has_facet<my_facet>(loc));
    return 0;
}
