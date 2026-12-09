struct E {
    E() {}
    E(const E&) {}
    ~E() {}
};
int main() {
    bool caught = false;
    try { E e; throw e; }
    catch (E) { caught = true; }
    return caught ? 0 : 1;
}
