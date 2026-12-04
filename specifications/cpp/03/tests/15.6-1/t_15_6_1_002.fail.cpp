struct E {
private:
    ~E();
};

int main() {
    try { } catch (E) { }
    return 0;
}
